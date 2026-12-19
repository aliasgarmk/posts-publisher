package com.aliasgar.postspublisher.drive;

import com.aliasgar.postspublisher.config.PostsProperties;
import org.h2.tools.RunScript;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Loads the in-memory H2 database from a SQL script in the Google Drive folder, and writes it
 * back. A live H2 file can't be kept there: syncing it while it is open can corrupt it.
 */
@Component
public class DatabaseSnapshot {

    public static final String FILE_NAME = "posts-publisher-db.sql";

    private static final Logger log = LoggerFactory.getLogger(DatabaseSnapshot.class);

    private final Path folder;
    private final Path file;

    /** Checksum of our own dump when it was last in step with the file. Not the same as fileMd5
     *  after a restore, because H2 gives its user a new random salt in each database. */
    private String savedMd5;
    /** Checksum of the file as this process last read or wrote it; null if there was none. */
    private String fileMd5;

    public DatabaseSnapshot(PostsProperties properties) {
        this.folder = Paths.get(properties.getContentDir());
        this.file = folder.resolve(FILE_NAME);
    }

    /**
     * Any failure here must stop startup: carrying on with an empty database would later
     * overwrite the real data.
     */
    public synchronized void restoreInto(DataSource dataSource) {
        try {
            requireFolder();
            if (!Files.exists(file)) {
                log.warn("No {} — starting with an empty database.", file);
                return;
            }
            byte[] script = Files.readAllBytes(file);
            try (Connection connection = dataSource.getConnection()) {
                RunScript.execute(connection,
                        new InputStreamReader(new ByteArrayInputStream(script), StandardCharsets.UTF_8));
            }
            fileMd5 = DigestUtils.md5DigestAsHex(script);
            savedMd5 = DigestUtils.md5DigestAsHex(dump(dataSource));
            log.info("Database loaded from {} ({} bytes).", file, script.length);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("Could not load the database: " + e.getMessage(), e);
        }
    }

    /** Writes the database to the Drive folder if it has changed since the last time. */
    public synchronized void saveIfChanged(DataSource dataSource) throws IOException, SQLException {
        byte[] script = dump(dataSource);
        String md5 = DigestUtils.md5DigestAsHex(script);
        if (md5.equals(savedMd5)) {
            return;
        }

        requireFolder();
        String current = Files.exists(file) ? DigestUtils.md5DigestAsHex(Files.readAllBytes(file)) : null;
        if (!Objects.equals(current, fileMd5)) {
            throw new IOException(FILE_NAME + " was changed by something else, possibly this app running on "
                    + "another computer. It has not been overwritten; restart to load that version.");
        }

        // Write next to it, then swap, so a crash can't leave half a database behind.
        Path temp = folder.resolve(FILE_NAME + ".tmp");
        Files.write(temp, script);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        fileMd5 = md5;
        savedMd5 = md5;
    }

    private void requireFolder() throws IOException {
        if (!Files.isDirectory(folder)) {
            throw new IOException("Google Drive folder not found: " + folder
                    + ". Is Google Drive for desktop running and signed in?");
        }
    }

    /** SCRIPT without a TO clause returns the statements as rows instead of writing a file. */
    private static byte[] dump(DataSource dataSource) throws SQLException {
        StringBuilder script = new StringBuilder();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SCRIPT")) {
            while (rows.next()) {
                script.append(rows.getString(1)).append('\n');
            }
        }
        return script.toString().getBytes(StandardCharsets.UTF_8);
    }
}
