# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project overview

`posts-publisher` is a Spring Boot 3.3.5 / Java 17 dashboard for publishing Markdown posts across LinkedIn, Hashnode, Dev.to, Medium, and Quora. It reads a `tracker.md` spreadsheet and a directory of `.md` content files (configured via env vars; defaults to `H:/My Drive/PostsPublisher`, a Google Drive for desktop folder). Publication state is kept in an in-memory H2 database that is loaded from and saved to the same folder. Keep app data out of local folders.

## Commands

All commands run from `posts-publisher/`:

```bash
# Build and test
mvn package

# Run locally (app on :8080; Google Drive for desktop must be running)
mvn spring-boot:run

# Build and run via Docker. Needs POSTS_DRIVE_FOLDER on a real disk (Drive set to "Mirror files"):
# Docker sees a streamed drive (H:) as an empty folder.
cp .env.example .env   # fill in credentials first
docker compose up --build
```

## Configuration

API credentials are injected via environment variables. Copy `.env.example` to `.env` and fill in values before running Docker. For local dev, set the same vars in your shell or IDE run configuration. The `application.yml` defaults use empty strings, so missing credentials produce a clear `PublishException` rather than a startup failure.

The two path variables:
- `POSTS_CONTENT_DIR` — directory containing the `.md` content files
- `POSTS_TRACKER_FILE` — path to `tracker.md` (defaults to `tracker.md` in the content dir)

## Architecture

### Request flow

```
GET /       → DashboardController
               → TrackerService.loadEntries()        (reads tracker.md each request)
               → PostPublicationRepository.findAll() (single DB query)
               → in-memory join on (slug, platform) → List<PostRow> → Thymeleaf dashboard

POST /publish/{slug}/{platform} → DashboardController
               → PublishingOrchestrator.publish()
```

### Publishing pipeline (`PublishingOrchestrator`)

The orchestrator is deliberately **not** `@Transactional`. Each DB write uses `PublicationStatusService` with `Propagation.REQUIRES_NEW` so the connection is released before the HTTP call:

1. `statusService.initRecord()` — writes `PUBLISHING`, commits, releases connection
2. `contentService.getContent()` — reads `.md` file from disk
3. `publisher.publish()` — HTTP call to platform API (no DB connection held)
4. `statusService.markPublished()` or `markFailed()` — writes final status, commits

This prevents a slow API call from blocking H2 connections for concurrent dashboard loads.

### Platform publishers (`service/platform/`)

Each platform implements `PlatformPublisher` (one `@Service` per enum value in `Platform`). They are auto-discovered via constructor injection of `List<PlatformPublisher>` into `PublishingOrchestrator`, which builds a `Map<Platform, PlatformPublisher>`.

- **Quora** has no public API — `QuoraPublisher.publish()` returns `"CLIPBOARD_COPY"` immediately. The actual copy-to-clipboard happens client-side via `GET /content/{slug}/quora` (returns `text/plain`).
- **LinkedIn** strips Markdown to plain text via `MarkdownStripper` before posting (LinkedIn API does not render Markdown).

### tracker.md format

```
| # | Topic | Assigned Date | Promo? | LinkedIn File | Article File | Status |
|---|-------|--------------|--------|--------------|-------------|--------|
| 1 | Topic name | Mon, Jul 6 | No | linkedin_slug.md | article_slug.md | Generated |
```

- Slug is derived from the LinkedIn filename: `linkedin_X.md` → `X`
- Date format: `"Mon, Jul 6"` — day-of-week prefix, no year; year is hardcoded to **2026** in `TrackerService.parseDate()`
- Malformed rows are skipped with a `WARN` log; only a missing/unreadable file throws `TrackerParseException` (shown as an error banner, not a 500)

### Database

In-memory H2, stored as `posts-publisher-db.sql` in the content dir (`drive/` package). A live H2 file must not go there, because syncing an open database can corrupt it.
- `DatabaseSnapshot.restoreInto()` loads it before Hibernate starts. A missing Drive folder or failed load stops startup, so an empty DB can never overwrite the real one.
- `DatabaseSaver` is a servlet filter that saves after every non-GET request if the dump changed, retries every minute, and shows failures as a dashboard banner.
- Run one instance at a time: a save is refused if anything else changed the file.
- The H2 console is off because it writes a settings file to the home directory.

Schema managed by `ddl-auto: update`. Single entity: `PostPublication` with a `UNIQUE (post_slug, platform)` constraint that enforces idempotency.

## Adding a new platform

1. Add a value to the `Platform` enum
2. Add credentials to `PlatformsProperties` and `application.yml` / `.env.example`
3. Create a `@Service` implementing `PlatformPublisher` — Spring auto-registers it
4. Add the platform column to `DashboardController`, `PostRow`, and `dashboard.html`
