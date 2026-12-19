package com.aliasgar.postspublisher;

import com.aliasgar.postspublisher.config.PostsProperties;
import com.aliasgar.postspublisher.drive.DatabaseSnapshot;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole app, with an ordinary folder standing in for the Google Drive one. */
@SpringBootTest
@AutoConfigureMockMvc
class DriveFolderAppTest {

    private static final String TRACKER = """
            | # | Topic | Assigned Date | Promo? | LinkedIn File | Article File | Status |
            |---|-------|--------------|--------|--------------|-------------|--------|
            | 1 | Virtual threads | Mon, Jul 6 | No | linkedin_threads.md | article_threads.md | Generated |
            """;

    private static Path folder;

    @DynamicPropertySource
    static void driveFolder(DynamicPropertyRegistry registry) throws IOException {
        Files.createDirectories(Path.of("target"));
        folder = Files.createTempDirectory(Path.of("target"), "drive-").toAbsolutePath();
        Files.writeString(folder.resolve("tracker.md"), TRACKER);
        Files.writeString(folder.resolve("article_threads.md"), "# Threads");
        registry.add("posts.content-dir", folder::toString);
    }

    @Autowired private MockMvc mvc;

    private static DatabaseSnapshot snapshot(Path folder) {
        PostsProperties properties = new PostsProperties();
        properties.setContentDir(folder.toString());
        return new DatabaseSnapshot(properties);
    }

    @Test
    void readsTrackerAndArticles() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Virtual threads")));
        mvc.perform(get("/content/threads/quora")).andExpect(content().string("# Threads"));
    }

    @Test
    void publicationStatusSurvivesARestart() throws Exception {
        mvc.perform(post("/publish/threads/QUORA")).andExpect(status().is3xxRedirection());

        JdbcDataSource restarted = new JdbcDataSource();
        restarted.setURL("jdbc:h2:mem:restarted;DB_CLOSE_DELAY=-1");
        restarted.setUser("sa");
        snapshot(folder).restoreInto(restarted);

        assertThat(new JdbcTemplate(restarted).queryForObject(
                "select status from post_publication where post_slug = 'threads' and platform = 'QUORA'",
                String.class)).isEqualTo("PUBLISHED");
    }

    @Test
    void doesNotStartWithoutTheDriveFolder() {
        assertThatThrownBy(() -> snapshot(folder.resolve("missing")).restoreInto(new JdbcDataSource()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Is Google Drive for desktop running");
    }
}
