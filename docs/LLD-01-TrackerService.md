# LLD-01: TrackerService

> **Revision note:** Parsing made fully fault-tolerant. Malformed rows are skipped with a
> logged warning instead of crashing the dashboard. A pre-validation regex guards entry into
> the parse step. `TrackerParseException` is reserved only for file-not-found or zero valid rows.

---

## Purpose

Parse `tracker.md` into a typed in-memory list of `PostEntry` objects. Called fresh on every
`GET /` request (24 rows, negligible I/O — no caching needed).

---

## Input: tracker.md format

```
# Content Pipeline Tracker

| # | Topic | Assigned Date | Promo? | LinkedIn File | Article File | Status |
|---|-------|--------------|--------|--------------|-------------|--------|
| 1 | Why eventual consistency...   | Mon, Jul 6  | No       | linkedin_eventual-consistency.md | article_eventual-consistency.md | Generated |
| 3 | The difference between retry... | Fri, Jul 10 | **YES** | linkedin_retry-vs-idempotency.md | article_retry-vs-idempotency.md | Generated |
```

Expected manual edits over time: extra spaces, trailing whitespace, occasional missing pipes.
The parser must survive these without a `500` on the dashboard.

---

## Domain Model

```java
public record PostEntry(
    int number,           // column 1
    String topic,         // column 2
    LocalDate assignedDate, // column 3: "Mon, Jul 6" → 2026-07-06
    boolean isPromo,      // column 4: "**YES**" → true
    String linkedInFile,  // column 5: e.g. "linkedin_eventual-consistency.md"
    String articleFile,   // column 6: e.g. "article_eventual-consistency.md"
    String slug           // derived: "linkedin_X.md" → "X"
) {}
```

---

## Row Identification

### Pre-filter: structural validity
Before parsing, each line must pass two guards:

```java
private static final Pattern DATA_ROW = Pattern.compile(
    "^\\|\\s*\\d+\\s*\\|.+\\|.+\\|.+\\|.+\\.md\\s*\\|.+\\.md\\s*\\|.+\\|\\s*$"
);

private boolean isDataRow(String line) {
    // Fast reject: separator rows, header row, non-table lines
    if (!line.startsWith("|")) return false;
    if (line.contains("---|"))  return false;
    if (line.contains("| # |")) return false;
    // Structural validation: must have a leading number and two .md filenames
    return DATA_ROW.matcher(line).matches();
}
```

The regex enforces:
- First cell is numeric (`\d+`)
- At least two cells containing `.md` filenames (columns 5 and 6)
- Proper pipe enclosure on both ends

Lines that pass `startsWith("|")` but fail the regex are skipped with a `WARN` log so the
dashboard stays up even if tracker.md has summary rows or extra formatting.

---

## Column Extraction

```java
private String[] extractCells(String line) {
    // Split on | and trim. Index 0 and last are empty (before/after outer pipes).
    String[] raw = line.split("\\|", -1);
    // Trim all cells
    String[] cells = Arrays.stream(raw)
        .map(String::trim)
        .toArray(String[]::new);
    return cells;
    // Expected: cells[1]=# cells[2]=topic cells[3]=date cells[4]=promo
    //           cells[5]=linkedin file  cells[6]=article file  cells[7]=status
}
```

Minimum required array length after split: **9** (indices 0–8).
- `cells[0]` = `""` (before the first `|`)
- `cells[1]`–`cells[7]` = the 7 data columns
- `cells[8]` = `""` (after the trailing `|`)

If `cells.length < 9`, log warn and skip — this handles accidental missing trailing pipes that
would otherwise cause `cells[7]` (Status) to be absent and shift `cells[6]` (Article File) into
`cells[7]`, silently corrupting the mapping.

---

## Per-Field Parsing

### Number (cells[1])
```java
int number = Integer.parseInt(cells[1].trim());
// NumberFormatException → log warn + skip row
```

### Assigned Date (cells[3])
Format: `"Mon, Jul 6"` or `"Wed, Aug 12"` — day-of-week prefix, no year, single or double digit day.

```java
private static final DateTimeFormatter DATE_FORMAT =
    DateTimeFormatter.ofPattern("MMM d yyyy", Locale.ENGLISH);

LocalDate parseDate(String raw) {
    // Strip day-of-week: "Mon, Jul 6" → "Jul 6"
    String stripped = raw.replaceFirst("^\\w+,\\s*", "").trim();
    // Append hardcoded year
    String withYear = stripped + " 2026";
    return LocalDate.parse(withYear, DATE_FORMAT);
    // DateTimeParseException → log warn + skip row (do NOT throw)
}
```

`MMM d yyyy` handles both single-digit (`Jul 6`) and double-digit (`Aug 12`) day values correctly.

### Promo flag (cells[4])
```java
boolean isPromo = "**YES**".equals(cells[4].trim());
// "No", "no", "", or anything else → false (no exception possible)
```

### Filenames (cells[5], cells[6])
```java
String linkedInFile = cells[5].trim();   // e.g. "linkedin_eventual-consistency.md"
String articleFile  = cells[6].trim();   // e.g. "article_eventual-consistency.md"

// Validate both end in .md (regex already confirmed this, belt-and-suspenders)
if (!linkedInFile.endsWith(".md") || !articleFile.endsWith(".md")) {
    log.warn("Row {} has invalid filenames — skipped", cells[1]);
    return Optional.empty();
}
```

### Slug derivation
```java
String slug = linkedInFile
    .replaceFirst("^linkedin_", "")
    .replaceFirst("\\.md$", "");
// "linkedin_eventual-consistency.md" → "eventual-consistency"
```

---

## Full Class Design

```java
@Service
@Slf4j
public class TrackerService {

    private static final Pattern DATA_ROW = Pattern.compile(
        "^\\|\\s*\\d+\\s*\\|.+\\|.+\\|.+\\|.+\\.md\\s*\\|.+\\.md\\s*\\|.+\\|\\s*$"
    );
    private static final DateTimeFormatter DATE_FORMAT =
        DateTimeFormatter.ofPattern("MMM d yyyy", Locale.ENGLISH);

    private final PlatformProperties props;

    public List<PostEntry> loadEntries() {
        Path trackerPath = Paths.get(props.getPosts().getTrackerFile());
        if (!Files.exists(trackerPath)) {
            throw new TrackerParseException("tracker.md not found at: " + trackerPath.toAbsolutePath());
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
            log.warn("TrackerService: no valid data rows found in tracker.md");
            // Return empty list; dashboard renders "No posts found" — do not throw
        }
        return entries;
    }

    private boolean isDataRow(String line) {
        if (!line.startsWith("|")) return false;
        if (line.contains("---|"))  return false;
        if (line.contains("| # |")) return false;
        return DATA_ROW.matcher(line).matches();
    }

    private Optional<PostEntry> tryParseLine(String line) {
        try {
            String[] cells = Arrays.stream(line.split("\\|", -1))
                .map(String::trim)
                .toArray(String[]::new);

            if (cells.length < 9) {
                log.warn("TrackerService: row has fewer than 9 cells (missing trailing pipe?), skipping: {}", line);
                return Optional.empty();
            }

            int number       = Integer.parseInt(cells[1]);
            String topic     = cells[2];
            LocalDate date   = parseDate(cells[3]);
            boolean isPromo  = "**YES**".equals(cells[4]);
            String liFile    = cells[5];
            String artFile   = cells[6];

            if (!liFile.endsWith(".md") || !artFile.endsWith(".md")) {
                log.warn("TrackerService: invalid filenames on row {}, skipping", number);
                return Optional.empty();
            }

            String slug = liFile.replaceFirst("^linkedin_", "").replaceFirst("\\.md$", "");
            return Optional.of(new PostEntry(number, topic, date, isPromo, liFile, artFile, slug));

        } catch (Exception e) {
            log.warn("TrackerService: failed to parse row '{}': {}", line, e.getMessage());
            return Optional.empty();
        }
    }

    private LocalDate parseDate(String raw) {
        String stripped = raw.replaceFirst("^\\w+,\\s*", "").trim();
        return LocalDate.parse(stripped + " 2026", DATE_FORMAT);
    }
}
```

---

## TrackerParseException

```java
public class TrackerParseException extends RuntimeException {
    public TrackerParseException(String message) { super(message); }
    public TrackerParseException(String message, Throwable cause) { super(message, cause); }
}
```

`DashboardController` catches this and renders an error banner at the top of the dashboard page
(not a `500` page) so the user can see the path problem and fix it without a restart.

---

## Error Case Summary

| Situation | Behaviour |
|---|---|
| File not found | `TrackerParseException` → error banner in dashboard |
| File not readable (permissions) | `TrackerParseException` wrapping `IOException` |
| Row has < 8 cells (missing pipe) | `log.warn` + skip row; rest of page loads |
| Number field not numeric | `log.warn` + skip row |
| Date cannot be parsed | `log.warn` + skip row |
| Filenames don't end in `.md` | `log.warn` + skip row |
| Zero valid rows after parsing | `log.warn`; dashboard shows "No posts found" |
| Any other unexpected exception per row | `log.warn` + skip row (outer `catch (Exception e)` guard) |
