# LLD-02: Platform Publishers

> **Revision note:** LinkedIn endpoint updated from deprecated `/v2/ugcPosts` to Community
> Management API (`/rest/posts`). Markdown stripping utility formalised for LinkedIn.
> Medium `contentFormat` requirement explicitly called out. Transaction boundary
> responsibility moved to LLD-04 (PublishingOrchestrator).

---

## Interface

```java
public interface PlatformPublisher {
    Platform platform();

    /**
     * Publishes content to the platform.
     * Implementations must NOT open or hold any DB transactions.
     * @return the public URL or platform-specific ID of the published post
     * @throws PublishException wrapping HTTP status + response body on API failure
     */
    String publish(String title, String markdownContent) throws PublishException;
}

public class PublishException extends RuntimeException {
    private final int httpStatus;   // 0 if network-level failure (no HTTP response)
    public PublishException(String message, int httpStatus, Throwable cause) { ... }
    public int getHttpStatus() { return httpStatus; }
}
```

All publishers use Spring's `RestClient` (injected as a `@Bean` in `AppConfig`, shared instance).

---

## Shared Utility: MarkdownStripper

Used exclusively by `LinkedInPublisher` because LinkedIn renders zero markdown.

```java
public final class MarkdownStripper {

    private MarkdownStripper() {}

    public static String toPlainText(String markdown) {
        if (markdown == null) return "";
        return markdown
            // --- Structural elements first (order matters: strip block-level before inline) ---
            .replaceAll("(?m)^#{1,6}\\s+", "")           // ## **Heading** → **Heading** (bold stripped next)
            .replaceAll("(?m)^[-*]\\s+", "- ")            // normalise bullet markers
            .replaceAll("(?m)^---+$", "")                 // horizontal rules
            // --- Inline formatting after structure is clean ---
            .replaceAll("\\*\\*(.+?)\\*\\*", "$1")        // **bold** → bold
            .replaceAll("\\*(.+?)\\*", "$1")               // *italic* → italic
            .replaceAll("`(.+?)`", "$1")                   // `code` → code
            .replaceAll("\\[([^]]+)]\\([^)]+\\)", "$1")   // [text](url) → text
            // --- Cleanup ---
            .replaceAll("\n{3,}", "\n\n")                  // collapse excess blank lines
            .trim();
    }
}
```

Hashtags (`#distributedsystems`) are NOT stripped — the regex targets only heading markers at line
start (`^#{1,6}\s+`) and will not affect inline hashtags in the middle/end of a line.

---

## 1. LinkedInPublisher

### Endpoint (Community Management API — replaces deprecated `/v2/ugcPosts`)

```
POST https://api.linkedin.com/rest/posts
```

### Required Headers

```
Authorization: Bearer {linkedin.access-token}
LinkedIn-Version: 202312
X-Restli-Protocol-Version: 2.0.0
Content-Type: application/json
```

`LinkedIn-Version` pins to a specific API version. Use `202312` (December 2023) as the minimum;
update only when LinkedIn deprecates it. Check the [LinkedIn changelog](https://learn.microsoft.com/en-us/linkedin/marketing/versioning) for new versions.

### Author URN

`author` must be `"urn:li:person:{personId}"`. The `personId` is obtained once via:
```
GET https://api.linkedin.com/v2/userinfo
Authorization: Bearer {token}
```
Response field: `sub`. Store as `linkedin.author-urn` in config.

### Request Body

```json
{
  "author": "urn:li:person:{linkedin.author-urn}",
  "commentary": "<MarkdownStripper.toPlainText(content)>",
  "visibility": "PUBLIC",
  "distribution": {
    "feedDistribution": "MAIN_FEED",
    "targetEntities": [],
    "thirdPartyDistributionChannels": []
  },
  "lifecycleState": "PUBLISHED",
  "isReshareDisabledByAuthor": false
}
```

Key change from old API: `commentary` (flat string) replaces the nested
`specificContent.com.linkedin.ugc.ShareContent.shareCommentary.text` structure.

### Success Response

```
201 Created
x-restli-id: urn:li:share:7XXXXXXXXXXXXXXXXX   ← post URN is in this response header
```

Return value: the `x-restli-id` header value (not body — body is empty on 201).

```java
ResponseEntity<Void> response = restClient.post()
    .uri("https://api.linkedin.com/rest/posts")
    .header("LinkedIn-Version", "202312")
    .header("X-Restli-Protocol-Version", "2.0.0")
    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
    .body(payload)
    .retrieve()
    .toBodilessEntity();

String postUrn = response.getHeaders().getFirst("x-restli-id");
```

### Error Handling

| HTTP Status | Message stored |
|---|---|
| `401` | "LinkedIn access token is invalid or expired. Re-generate at developer.linkedin.com." |
| `403` | "LinkedIn app lacks w_member_social permission scope." |
| `422` | Full response body (character limit 2000) |
| `429` | "LinkedIn rate limit hit. Wait and retry." |
| Network timeout | `PublishException("LinkedIn API timed out", 0, cause)` |

---

## 2. HashnodePublisher

**Endpoint:** `POST https://gql.hashnode.com`

**Auth:** `Authorization: Bearer {hashnode.api-token}`

**GraphQL mutation:**
```graphql
mutation PublishPost($input: PublishPostInput!) {
  publishPost(input: $input) {
    post {
      id
      url
    }
  }
}
```

**Variables:**
```json
{
  "input": {
    "title": "<entry.topic()>",
    "contentMarkdown": "<full markdown — no stripping needed>",
    "publicationId": "<hashnode.publication-id>",
    "tags": []
  }
}
```

**Request body — Java serialization (use `Map.of` to guarantee correct nesting):**

```java
Map<String, Object> requestBody = Map.of(
    "query", "mutation PublishPost($input: PublishPostInput!) { publishPost(input: $input) { post { id url } } }",
    "variables", Map.of(
        "input", Map.of(
            "title",           title,
            "contentMarkdown", markdownContent,
            "publicationId",   publicationId,
            "tags",            List.of()
        )
    )
);
```

`RestClient` serialises this `Map` to JSON via Jackson, producing the required two-level nesting:
`variables.input.*`. Do **not** pre-serialize the `variables` value to a string — `RestClient` must
receive the full object graph so Jackson controls the final JSON structure.

**Success response:** `200 OK`
```json
{
  "data": { "publishPost": { "post": { "id": "...", "url": "https://yourhandle.hashnode.dev/slug" } } }
}
```
Return value: `data.publishPost.post.url`

**Error handling:**
- GraphQL returns `200 OK` even on errors. Always check for `"errors"` key in response.
- If `errors` array is non-empty: throw `PublishException(errors[0].message, 200, null)`

---

## 3. DevToPublisher

**Endpoint:** `POST https://dev.to/api/articles`

**Auth:** `api-key: {devto.api-key}` (custom header, not `Authorization`)

**Request body:**
```json
{
  "article": {
    "title": "<entry.topic()>",
    "body_markdown": "<full markdown>",
    "published": true,
    "tags": []
  }
}
```

**Success response:** `201 Created`
```json
{ "id": 123456, "url": "https://dev.to/username/slug-xyz" }
```
Return value: `url` field.

**Error handling:**
- `401` → "Dev.to API key invalid or missing"
- `422` → "Dev.to rejected the article — check for duplicate title" (include body)

---

## 4. MediumPublisher

**Endpoint:** `POST https://api.medium.com/v1/users/{medium.author-id}/posts`

**Auth:** `Authorization: Bearer {medium.integration-token}`

**Request body:**
```json
{
  "title": "<entry.topic()>",
  "contentFormat": "markdown",
  "content": "<full markdown>",
  "publishStatus": "public",
  "tags": []
}
```

`"contentFormat": "markdown"` is **required**. Omitting it defaults to `"html"`, causing markdown
to render as literal characters.

To get `author-id`, call:
```
GET https://api.medium.com/v1/me
Authorization: Bearer {integration-token}
```
Response field: `data.id`. Store as `medium.author-id` in config.

**Success response:** `201 Created`
```json
{ "data": { "id": "...", "url": "https://medium.com/@username/slug-id" } }
```
Return value: `data.url`

**Limitation note:** Medium stopped issuing new Integration Tokens to most users in 2023.
If `integration-token` or `author-id` is blank, the publisher throws `PublishException` at
call time (not at startup) so the other platforms still work.

**Error handling:**
- `401` → "Medium integration token invalid or expired"
- `403` → "Medium: publishing permission denied"

---

## 5. QuoraPublisher

Quora has no public posting API. No HTTP call is made.

```java
@Service
public class QuoraPublisher implements PlatformPublisher {

    @Override
    public Platform platform() { return Platform.QUORA; }

    @Override
    public String publish(String title, String markdownContent) {
        return "CLIPBOARD_COPY";
    }
}
```

The dashboard treats `"CLIPBOARD_COPY"` as a special sentinel: renders a green "Copied" badge
with a note "Paste manually into Quora editor." The client-side clipboard flow is in LLD-03.

---

## Shared: ContentService

```java
@Service
public class ContentService {

    private final PlatformProperties props;

    public String getContent(PostEntry entry, Platform platform) throws ContentReadException {
        String filename = (platform == Platform.LINKEDIN)
            ? entry.linkedInFile()
            : entry.articleFile();
        Path filePath = Paths.get(props.getPosts().getContentDir()).resolve(filename);
        if (!Files.exists(filePath)) {
            throw new ContentReadException("Content file not found: " + filePath);
        }
        return Files.readString(filePath, StandardCharsets.UTF_8);
    }

    public String getTitle(PostEntry entry) {
        return entry.topic();
    }
}
```

`ContentReadException` is unchecked. The orchestrator catches it and stores the message as the
error on the `PostPublication` record — same failure path as `PublishException`.

---

## RestClient Configuration

```java
@Configuration
public class AppConfig {

    @Bean
    public RestClient restClient() {
        return RestClient.builder()
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .build();
    }
}
```

Each publisher adds platform-specific headers per call (not as defaults) to avoid header
bleed-through between publishers sharing the same `RestClient` instance.
