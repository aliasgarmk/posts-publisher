package com.aliasgar.postspublisher.service;

import com.aliasgar.postspublisher.config.PostsProperties;
import com.aliasgar.postspublisher.domain.PostEntry;
import com.aliasgar.postspublisher.exception.TrackerParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class TrackerService {

    private static final Logger log = LoggerFactory.getLogger(TrackerService.class);

    private static final Pattern DATA_ROW = Pattern.compile(
            "^\\|\\s*\\d+\\s*\\|.+\\|.+\\|.+\\|.+\\.md\\s*\\|.+\\.md\\s*\\|.+\\|\\s*$"
    );
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d yyyy", Locale.ENGLISH);

    private final PostsProperties props;

    public TrackerService(PostsProperties props) {
        this.props = props;
    }

    public List<PostEntry> loadEntries() {
        Path trackerPath = Paths.get(props.getTrackerFile());
        if (!Files.exists(trackerPath)) {
            throw new TrackerParseException(
                    "tracker.md not found at: " + trackerPath.toAbsolutePath());
        }

        List<String> lines;
        try {
            lines = Files.readAllLines(trackerPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new TrackerParseException("Cannot read tracker.md: " + e.getMessage(), e);
        }

        List<PostEntry> entries = lines.stream()
                .filter(this::isDataRow)
                .map(this::tryParseLine)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .sorted(Comparator.comparing(PostEntry::assignedDate))
                .toList();

        if (entries.isEmpty()) {
            log.warn("TrackerService: no valid data rows found in {}", trackerPath.toAbsolutePath());
        }
        return entries;
    }

    public Optional<PostEntry> findBySlug(String slug) {
        return loadEntries().stream()
                .filter(e -> e.slug().equals(slug))
                .findFirst();
    }

    private boolean isDataRow(String line) {
        if (line == null || !line.startsWith("|")) return false;
        if (line.contains("---|"))  return false;
        if (line.contains("| # |")) return false;
        return DATA_ROW.matcher(line).matches();
    }

    private Optional<PostEntry> tryParseLine(String line) {
        try {
            String[] cells = Arrays.stream(line.split("\\|", -1))
                    .map(String::trim)
                    .toArray(String[]::new);

            // Expect 9 cells: [0]="" [1]=# [2]=topic [3]=date [4]=promo
            //                 [5]=linkedin file [6]=article file [7]=status [8]=""
            if (cells.length < 9) {
                log.warn("TrackerService: row has {} cells (expected 9+), skipping: {}", cells.length, line);
                return Optional.empty();
            }

            int number       = Integer.parseInt(cells[1]);
            String topic     = cells[2];
            LocalDate date   = parseDate(cells[3]);
            boolean promo    = "**YES**".equals(cells[4]);
            String liFile    = cells[5];
            String artFile   = cells[6];

            if (!liFile.endsWith(".md") || !artFile.endsWith(".md")) {
                log.warn("TrackerService: row {} has invalid filenames, skipping", number);
                return Optional.empty();
            }

            String slug = liFile
                    .replaceFirst("^linkedin_", "")
                    .replaceFirst("\\.md$", "");

            return Optional.of(new PostEntry(number, topic, date, promo, liFile, artFile, slug));

        } catch (Exception e) {
            log.warn("TrackerService: failed to parse row '{}': {}", line, e.getMessage());
            return Optional.empty();
        }
    }

    private LocalDate parseDate(String raw) {
        // "Mon, Jul 6" → strip day-of-week → "Jul 6" → append year → "Jul 6 2026"
        String stripped = raw.replaceFirst("^\\w+,\\s*", "").trim();
        return LocalDate.parse(stripped + " 2026", DATE_FORMAT);
    }
}
