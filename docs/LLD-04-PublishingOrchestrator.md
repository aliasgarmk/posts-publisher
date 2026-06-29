# LLD-04: PublishingOrchestrator & PostPublicationRepository

> **Revision note:** Transaction boundary separated from HTTP I/O. A dedicated
> `PublicationStatusService` owns all `@Transactional` DB operations. The orchestrator
> itself is NOT transactional so no DB connection is held open during network calls.
> `PUBLISHING` status added as an intermediate state visible in the dashboard.

---

## Transaction Problem (and Fix)

### The Problem
If `PublishingOrchestrator.publish()` is annotated `@Transactional`, Spring keeps the H2 DB
connection open for the entire method duration — including the external HTTP call to LinkedIn /
Hashnode / etc. A 5s API timeout = 5s of held connection. On a thread-per-request server this
means one stuck publish action can block other dashboard loads.

### The Fix: Separate transaction methods from I/O

```
┌────────────────────────────────────────────────────────────────┐
│  PublishingOrchestrator  (NO @Transactional)                   │
│                                                                 │
│  1. statusService.initRecord()   ← @Transactional, commits     │
│                                    → DB connection released     │
│                                                                 │
│  2. publisher.publish(...)       ← HTTP call (no DB conn)      │
│                                                                 │
│  3. statusService.markPublished()  ← @Transactional, commits   │
│     or statusService.markFailed()  ← @Transactional, commits   │
└────────────────────────────────────────────────────────────────┘
```

`PublicationStatusService` uses `Propagation.REQUIRES_NEW` on each method, ensuring each
status update runs in its own transaction that commits immediately on return.

---

## PublicationStatus Enum

```java
public enum PublicationStatus {
    PENDING,      // no publish attempt made yet
    PUBLISHING,   // HTTP call in progress (set before the call, committed before network I/O)
    PUBLISHED,    // success — platform returned a URL/URN
    FAILED        // API returned an error or network failure occurred
}
```

`PUBLISHING` is visible in the dashboard as an amber "In Progress" badge. If the app crashes mid-
publish, the record stays `PUBLISHING` and the user can retry (the idempotency guard checks for
`PUBLISHED` only, so `PUBLISHING` is retriable).

---

## PublicationStatusService

```java
@Service
public class PublicationStatusService {

    private final PostPublicationRepository repository;

    /**
     * Transitions record to PUBLISHING, or returns the existing PUBLISHED record unchanged.
     * Commits the transaction before returning.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PostPublication initRecord(String slug, String platform) {
        Optional<PostPublication> existing =
            repository.findByPostSlugAndPlatform(slug, platform);

        if (existing.isPresent()
                && existing.get().getStatus() == PublicationStatus.PUBLISHED) {
            return existing.get();   // caller checks: if PUBLISHED, short-circuit
        }

        PostPublication record = existing.orElseGet(
            () -> new PostPublication(slug, platform)
        );
        record.setStatus(PublicationStatus.PUBLISHING);
        return repository.save(record);
    }   // transaction commits here — DB connection released

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markPublished(Long id, String platformPostId) {
        PostPublication record = repository.findById(id).orElseThrow();
        record.setStatus(PublicationStatus.PUBLISHED);
        record.setPlatformPostId(platformPostId);
        record.setPublishedAt(LocalDateTime.now());
        record.setErrorMessage(null);
        repository.save(record);
    }   // transaction commits here

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long id, String errorMessage) {
        PostPublication record = repository.findById(id).orElseThrow();
        record.setStatus(PublicationStatus.FAILED);
        record.setErrorMessage(truncate(errorMessage, 2000));
        repository.save(record);
    }   // transaction commits here

    private String truncate(String s, int max) {
        return s != null && s.length() > max ? s.substring(0, max) : s;
    }
}
```

---

## PublishingOrchestrator

```java
@Service   // deliberately NOT @Transactional
public class PublishingOrchestrator {

    private final Map<Platform, PlatformPublisher> publishers;
    private final ContentService contentService;
    private final PublicationStatusService statusService;

    @Autowired
    public PublishingOrchestrator(List<PlatformPublisher> publisherList,
                                  ContentService contentService,
                                  PublicationStatusService statusService) {
        this.publishers = publisherList.stream()
            .collect(Collectors.toMap(PlatformPublisher::platform, p -> p));
        this.contentService = contentService;
        this.statusService  = statusService;
    }

    public PublishResult publish(PostEntry entry, Platform platform) {

        // Step 1: DB write (PUBLISHING) — own transaction, commits before HTTP
        PostPublication record = statusService.initRecord(entry.slug(), platform.name());

        if (record.getStatus() == PublicationStatus.PUBLISHED) {
            return PublishResult.alreadyPublished(record.getPlatformPostId());
        }

        // Step 2: Read content (file I/O, no DB transaction)
        String content;
        try {
            content = contentService.getContent(entry, platform);
        } catch (ContentReadException e) {
            statusService.markFailed(record.getId(), e.getMessage());
            return PublishResult.failed(e.getMessage());
        }

        String title = contentService.getTitle(entry);

        // Step 3: HTTP call — no open DB connection
        try {
            String platformPostId = publishers.get(platform).publish(title, content);

            // Step 4a: DB write (PUBLISHED) — own transaction, commits immediately
            statusService.markPublished(record.getId(), platformPostId);
            return PublishResult.success(platformPostId);

        } catch (PublishException e) {

            // Step 4b: DB write (FAILED) — own transaction, commits immediately
            statusService.markFailed(record.getId(), e.getMessage());
            return PublishResult.failed(e.getMessage());
        }
    }
}
```

---

## PostPublication (JPA Entity)

```java
@Entity
@Table(
    name = "post_publication",
    uniqueConstraints = @UniqueConstraint(columnNames = {"post_slug", "platform"})
)
public class PostPublication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_slug", nullable = false, length = 255)
    private String postSlug;

    @Column(nullable = false, length = 30)
    private String platform;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PublicationStatus status;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "platform_post_id", length = 500)
    private String platformPostId;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    // Convenience constructor for new records
    public PostPublication(String postSlug, String platform) {
        this.postSlug = postSlug;
        this.platform = platform;
        this.status   = PublicationStatus.PENDING;
    }
}
```

---

## PostPublicationRepository

```java
public interface PostPublicationRepository extends JpaRepository<PostPublication, Long> {

    Optional<PostPublication> findByPostSlugAndPlatform(String postSlug, String platform);

    // Dashboard load: one query, group in-memory — avoids N×5 queries for 24 rows
    List<PostPublication> findAll();
}
```

Dashboard controller merges tracker entries with `findAll()` results using a `Map<String, Map<Platform, PostPublication>>` keyed by `(slug, platform)`.

---

## PublishResult Record

```java
public record PublishResult(
    PublicationStatus status,
    String platformPostId,
    String errorMessage
) {
    static PublishResult success(String postId) {
        return new PublishResult(PublicationStatus.PUBLISHED, postId, null);
    }
    static PublishResult failed(String error) {
        return new PublishResult(PublicationStatus.FAILED, null, error);
    }
    static PublishResult alreadyPublished(String postId) {
        return new PublishResult(PublicationStatus.PUBLISHED, postId, null);
    }
}
```

---

## Platform Enum

```java
public enum Platform {
    LINKEDIN,
    HASHNODE,
    DEVTO,
    MEDIUM,
    QUORA
}
```

---

## H2 Database Configuration

```yaml
spring:
  datasource:
    url: jdbc:h2:file:${user.home}/.posts-publisher/data;AUTO_SERVER=TRUE
    driver-class-name: org.h2.Driver
    username: sa
    password: ""
  jpa:
    database-platform: org.hibernate.dialect.H2Dialect
    hibernate:
      ddl-auto: update
    show-sql: false
  h2:
    console:
      enabled: true
      path: /h2-console
```

`AUTO_SERVER=TRUE` lets the H2 console (`/h2-console`) connect to the same file DB the app uses,
useful for inspecting `post_publication` rows without stopping the app.

DB file at `${user.home}/.posts-publisher/data` avoids OneDrive sync churn on the project folder.

---

## Design Verification Matrix (from PRD)

| Requirement | Component | Verification |
|---|---|---|
| FR-1 & FR-2 | `TrackerService` + `PostPublicationRepository` | `findAll()` + in-memory join on `post_slug` correlates tracker rows to DB status |
| FR-3 | `PublishingOrchestrator` + `PlatformPublisher` | HTTP POST → store URL; idempotency guard blocks re-post if `PUBLISHED` |
| FR-4 | `QuoraPublisher` + clipboard JS | `GET /content/{slug}/quora` returns `text/plain`; JS writes to `navigator.clipboard` |
| FR-5 | `PlatformProperties` `@ConfigurationProperties` | `POSTS_CONTENT_DIR` / `POSTS_TRACKER_FILE` env vars override defaults; startup logs resolved paths |
| NFR-5 | `PublicationStatusService.markFailed()` | Error message stored in DB; dashboard renders as tooltip on FAILED badge |
