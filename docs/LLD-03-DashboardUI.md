# LLD-03: Dashboard UI

## Technology

Thymeleaf (server-side rendered) + plain HTML/CSS + minimal vanilla JS for clipboard copy.
No npm, no webpack, no external CSS framework (keeps it fast and dependency-free).

---

## URL Routes

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/` | Render dashboard |
| `POST` | `/publish/{slug}/{platform}` | Trigger publish → redirect to `/` (PRG) |
| `GET` | `/content/{slug}/quora` | Return raw markdown as `text/plain` (for JS clipboard fetch) |

---

## Controller Model (`DashboardViewModel`)

```java
public record DashboardViewModel(
    List<PostRow> rows,
    LocalDate today
) {}

public record PostRow(
    PostEntry entry,
    Map<Platform, PostPublication> statusByPlatform,  // platform → DB record (may be null = PENDING)
    boolean isToday
) {}
```

`DashboardController.GET /`:
1. `trackerService.loadEntries()` → 24 `PostEntry`
2. `postPublicationRepository.findAll()` → group by `(postSlug, platform)`
3. Build `PostRow` list
4. Render `dashboard.html` with `DashboardViewModel`

---

## HTML Layout

```
┌─────────────────────────────────────────────────────────────────────┐
│  HEADER: "Content Publisher Dashboard"    Today: Mon, Jul 6 2026    │
├────┬───────────┬─────────────────────────────┬──────┬──────────────┤
│ #  │ Date      │ Topic                        │ Promo│ LI │ HN │ DT │ MD │ QR │
├────┼───────────┼─────────────────────────────┼──────┼────┼────┼────┤
│ 1  │ Jul 6 ★  │ Why eventual consistency...  │      │[▶] │[▶] │[▶] │[▶] │[C] │
│ 2  │ Jul 8    │ Idempotency in payment APIs  │      │[▶] │[▶] │[▶] │[▶] │[C] │
│ 3  │ Jul 10   │ The difference between retry │ ★    │[▶] │[▶] │[▶] │[▶] │[C] │
└────┴───────────┴─────────────────────────────┴──────┴────┴────┴────┴────┴────┘

Legend:  [▶] = Post button   [✓] = Published (green)   [✗] = Failed (red)   [C] = Copy (Quora)   ★ = Today / Promo
```

---

## Status Cell Logic (Thymeleaf)

Each platform cell renders one of three states:

### PENDING (no DB record or status=PENDING)
```html
<form method="post" th:action="@{/publish/{slug}/{platform}(slug=${row.entry.slug},platform=${p})}">
  <button type="submit" class="btn-post">Post</button>
</form>
```

### PUBLISHED
```html
<a th:href="${pub.platformPostId}" target="_blank" class="badge-ok">✓ Published</a>
```
(If `platformPostId` is `"CLIPBOARD_COPY"` for Quora, show "✓ Copied" without a link)

### FAILED
```html
<span class="badge-fail" th:title="${pub.errorMessage}">✗ Failed</span>
```

---

## Row Styling

```css
tr.today { background-color: #e8f4fd; }           /* soft blue */
.badge-promo { color: #b8860b; font-weight: bold; } /* gold star */
.badge-ok { color: #2e7d32; }                     /* green */
.badge-fail { color: #c62828; cursor: help; }     /* red + hover tooltip */
.btn-post { background: #1976d2; color: white; border: none; padding: 4px 10px; border-radius: 4px; }
```

---

## Quora Clipboard (Vanilla JS)

```javascript
document.querySelectorAll('.btn-quora-copy').forEach(btn => {
  btn.addEventListener('click', async () => {
    const slug = btn.dataset.slug;
    const response = await fetch(`/content/${slug}/quora`);
    const text = await response.text();
    await navigator.clipboard.writeText(text);
    btn.textContent = '✓ Copied';
    btn.disabled = true;
  });
});
```

The "Copy" button has `class="btn-quora-copy"` and `data-slug="${row.entry.slug}"`.

Note: `navigator.clipboard` requires `localhost` or HTTPS. Since the app runs on
`http://localhost:8080`, this works without any special configuration.

---

## Flash Messages (PRG Pattern)

After `POST /publish/{slug}/{platform}`, redirect to `GET /` with a query param:

```
GET /?msg=published&platform=DEVTO&slug=eventual-consistency
GET /?msg=failed&platform=DEVTO&slug=eventual-consistency
```

The controller reads `?msg` and adds a transient banner to the model. Shown at top of dashboard
for 1 page load only (not stored in session/cookie).

---

## Thymeleaf Template Structure

```
templates/
└── dashboard.html        (single file — 24 rows is small enough to not need fragments)
```

Key Thymeleaf expressions used:
- `th:each="row : ${model.rows}"` — iterate rows
- `th:classappend="${row.isToday} ? 'today'"` — highlight today
- `th:if` / `th:unless` on publication status
- `th:action` with path variables for the POST form
- `th:title="${pub.errorMessage}"` for hover tooltip on failed badge
