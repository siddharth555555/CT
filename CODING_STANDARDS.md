# CT Coding Standards

Rules for every change in this repo. Review each PR or commit against this list.
Items marked **(owner rule)** come straight from the project owner. The rest are standard practice.

---

## 1. Working process

- **Step by step.** Build one small piece, verify it, then move on. **(owner rule)**
- **Plan first, in few words.** For anything non-trivial, write a short plan (tables, endpoints, behaviour) and get a yes before coding. "Don't code yet" means plan only. **(owner rule)**
- **Short communication.** Plans and replies use as few words as possible: tables and bullets, no essays. **(owner rule)**
- **Done means green CI.** A change isn't done until GitHub Actions passes (backend `mvn verify` + frontend lint/build).
- **Update the docs with every change** **(owner rule)**:
  - the "CT Backend: What's Built" doc (sections, diagrams, change log)
  - `README.md` (endpoints, data model, config)
- **Commits:** one logical change per commit. The subject line says what changed, the body says why.

## 2. Data model

- **No unnecessary tables.** Every new table must justify itself. Before adding one, ask: can an existing table, a column or a config row hold this? **(owner rule)**
- **Separate tables only for a real one-to-many or many-to-many.** Example: `app_user` vs `project_member`, because one person has a different role per project.
- **Common tracking fields.** Every entity extends `BaseEntity` (`id`, `created_at`, `updated_at`, `created_by`, `updated_by`, `version`). Never redeclare these. **(owner rule)**
  - The only exception is a pure value list owned by a parent, e.g. `project_supplier_item`, `project_attribute`. The parent's tracking fields cover it.
- **Soft delete for relationships.** Membership-type rows (`project_member`, `project_supplier`) set `removed_at` and are never deleted, so history stays valid. Re-adding reactivates the row.
- **People remove plan items by status, not delete.** A stage taken out of a site's plan becomes `SKIPPED` and can be restored; only the automatic floor / type sync deletes untouched standard stages.
- **Constraints in the DB:** unique keys, foreign keys and NOT NULL go in the migration, not just in code.
- **Phones** are always stored normalized (`+91XXXXXXXXXX`) via `PhoneNumbers.normalize`.

## 3. Migrations

- **Flyway only.** `spring.jpa.hibernate.ddl-auto=none`. Hibernate never changes the schema.
- **New change = new file** (`V<n>__what.sql`). Never edit a migration that has been applied anywhere.
- **Comment each table** in SQL: what it is and why it exists.
- **Data fixes go in the same migration** as the schema change that needs them, e.g. renaming a role.

## 4. Configuration

- **Business config lives in the `app_config` table, not `application.properties`.** This covers roles → permissions, OTP, TTLs, public paths and item lists. **(owner rule)**
- `application.properties` holds only infrastructure (DB URL, ports) and env-var placeholders.
- **No cache, no Redis** for now. Config is read live on every call, so an edit applies on the next request. **(owner rule)**
- **Validate at startup.** Every key is checked in `ConfigService.validate`, and a bad row stops the app from starting. A new key must get a validation rule and a test.
- **Fail safe at runtime.** An unknown permission grants nothing; it never grants everything.
- **Secrets come from env vars** (`APP_JWT_SECRET`, `MSGCENTRAL_AUTH_TOKEN`). Never commit them, and never paste them in chat.
- **Per-environment settings are env vars too** (`APP_CORS_ORIGINS`, `PORT`, `VITE_API_URL` for the frontend build), with a default that works locally. Wire one hosted service to another with the host's reference variables (e.g. `${{Postgres.PGHOST}}`), not copied values.
- **Outside services sit behind a small interface picked by an env var**, so the vendor can change with config plus one class: `FileStorage` (`APP_STORAGE_TYPE`), `OtpProvider` (`APP_OTP_PROVIDER`). The dev/test version needs no account; a production version that lacks its credentials stops startup.

## 5. Security & access

- **Stateless JWT.** Everything is private by default; public paths come only from config.
- **Project access** uses `@PreAuthorize("@access.can(#projectId, 'PERMISSION')")` on the controller method. Never hand-roll checks in services.
  - Not a member or linked supplier → **404** (don't reveal the project exists)
  - Linked, but the role lacks the permission → **403**
- **"Who" rules go in the service.** A permission says what a role may do in general. Rules about which person may act on one record (the stage's own role, the milestone's payee, the side that didn't propose) are checked in the service and fail with `ACCESS_DENIED`.
- **Permissions in code, mapping in config.** Code checks a `Permission`; which `Role` has it lives in `app_config`.
- **Suppliers are not members.** Only the `SUPPLIER` role applies to them, and it has no `VIEW_PROJECT`.
- **Public endpoints that cost money or can be guessed are rate limited.** Login codes have a resend wait, per-phone, per-IP and app-wide hourly caps, and a wrong-code limit, all in `app_config` (`otp.*`). Tests never call a paid API: they use the dummy provider or a mock server. Check everything free before a paid call: the send step checks the number fits the purpose (log in needs an account, sign up needs one that has not joined) and sends no SMS otherwise.
- **CORS is an allow-list.** Only origins in `APP_CORS_ORIGINS` may call the API from a browser; tokens go in the `Authorization` header, never a cookie, so credentials are not allowed cross-origin.
- **Files only through the API.** Uploaded files are never on a public URL; the bucket stays private and every download checks project access. Check a file's type from its bytes, never its name or the browser's content type.
- **Platform-wide actions have their own check.** Things that belong to no project (supplier pages, the marketplace, CT admin) use `@admin.isAdmin()` (phones in config `platform.admins`) or a check in the service, never a project permission. Their history rows have no project.
- **Private rows stay hidden everywhere.** A row only its creator may see (an `ONLY_ME` vault document) is "not found" for everyone else, is left out of every list, and its audit detail names no content (e.g. "private document"), because the owner reads the history.

## 6. Error handling

- **One mapping class: `ErrorCode`.** Every error's code, HTTP status and message is defined there and nowhere else. **(owner rule)**
- **Throw only `new ApiException(ErrorCode.X)`.** No `ResponseStatusException`, no inline messages, no custom exception classes.
- **One response shape** (RFC 9457 ProblemDetail + `code`, plus `errors` for field problems), built only by `GlobalExceptionHandler`. That includes Spring Security's 401/403.
- **Unexpected errors** are logged server-side and return `INTERNAL_ERROR`. Never leak a stack trace or SQL.
- **Clients branch on `code`,** never on message text.

## 7. Validation **(owner rule)**

- **Shape checks on the DTO and path variables:** `@NotBlank`, `@Size`, `@Pattern`, `@Positive`, `@NotEmpty`, with `@Valid` on the body. Every input field gets limits.
- **Business checks in the service,** thrown as an `ErrorCode`. Examples: item in config list, last owner, already member.
- **Normalize input once,** at the service entry: trim, upper-case codes, normalize the phone.

## 8. Code structure

- **Package by feature:** `user`, `project`, `supplier`, `config`, `rbac`, `security`, `common`.
- **Thin controllers:** routing, `@Valid`, `@PreAuthorize`, then call the service. No logic.
- **Services hold the rules and transactions:** `@Transactional` on writes, `@Transactional(readOnly = true)` on reads.
- **Repositories:** derived queries first. Use `@EntityGraph` to avoid N+1 queries on list endpoints.
- **Not-found lookups** use the repository's `getOrThrow(...)` default method (one place per entity for its `*_NOT_FOUND` code), never a copied `findById(...).orElseThrow(...)`.
- **"Today"** is always `Dates.today()` (India time), never `LocalDate.now()`.
- **No unnecessary classes or DTOs.** **(owner rule)**
  - DTOs are Java `record`s with a static `from(entity)` mapper.
  - Add a DTO only when the API shape differs from what exists. Reuse existing ones (e.g. `ProjectResponse`).
  - No mapper frameworks, no interfaces with a single implementation, no empty layers.
- **No code duplication.** **(owner rule)**
  - Shared helpers go in `common` (`PhoneNumbers`, `Text`, `Codes`, `Dates`). Shared test helpers go in `ApiTestSupport` (logins, uploads/downloads, `config`/`setConfig`).
  - "By whom" on a list page: load the page's users in one query with `AppUserRepository.byIds` and show `AppUser.displayName()`.
  - Before adding a private helper, check that it doesn't already exist elsewhere.
- **Entities protect their state.** Expose intent methods (`remove()`, `reactivate()`, `mergeItems()`, `nameIfMissing()`), not bare setters.
- **Lists that grow are filtered and paged on the server.** Take `ListParams` (`q`, `from`, `to`, `sort`, `page`, `size`) plus the list's own filters, build one `Specification` with the `Specs` helpers, and return `PageResponse`. Page on the root entity only; load child collections for that page in a second query (no collection fetch with paging). Short fixed lists (the stage plan) can be filtered in the browser.
- **Negotiated terms share one model.** Anything agreed in rounds extends `Negotiable` and keeps its rounds in `terms_round`; whose turn it is lives in `TermsSides`. Don't copy those rules into a new feature.
- **Every change goes into the history.** A service method that writes project data calls `AuditLog.record(...)` in the same transaction, with a short detail (`Changes` builds "field old -> new"). Audit rows are only added: never updated or deleted. A correction is a new action (e.g. `CORRECTED`), not an overwrite that loses the old value.
- **Money visibility lives in `MoneyAccess`.** Who sees an order's rates, bills and payments, and who pays it, depends on whose money it is (`boughtBy`). Ask `MoneyAccess`; never check `VIEW_PAYMENTS` or a role directly for money.
- **Reports are computed, not stored.** Alerts and summaries are worked out from existing rows on each request (the `report` package). Add a table only when something must be remembered, such as a sent message or an acknowledged alert.
- **Readable over clever.** Short methods, clear names, early returns.

## 9. Comments **(owner rule)**

- A **Javadoc on every class** says what it is and any rule a reader must know.
- **Public service and controller methods** document behaviour and edge cases (what happens on duplicate, removed, missing).
- Comments explain **why**, not what the code already says. Delete stale comments.

## 10. Testing

- **Integration tests per feature** (`*IntegrationTest extends ApiTestSupport`) run against H2 in PostgreSQL mode with the real migrations.
- **Each test uses its own phone-number range** (the DB is shared).
- **Cover every rule:**
  - the happy path
  - each `ErrorCode` the feature can throw
  - 401 / 403 / 404 access
  - validation messages
- **Unit tests** for pure logic (config validation, phone normalization).
- **Assert on `code`,** not on message text, except for validation messages, which are part of the API.

## 11. Frontend

- **No UI or state libraries.** React, `fetch` and the small hash router in `hooks.ts`. Add a library only when it removes real code.
- **One API module.** Every call goes through `api.ts`; types mirror the backend records. Errors arrive as `ApiError` with the backend `code`.
- **The backend decides.** Buttons follow the backend rules to avoid dead ends, but the server still checks; show its error next to the button.
- **Shared rules in `rules.ts`, formats in `format.ts`.** No copied logic between screens (same "no duplication" rule as the backend).
- **One app for phone and desktop.** Same screens; CSS widens the layout at 900 px (bottom tabs on a phone, navy sidebar on a laptop). Keyboard focus visible, text contrast WCAG AA.
- **One look.** Colours come from the CSS variables in `index.css` (navy, amber, slate, status tints); amber is a fill, never text. Use the shared pieces (`card`, `pill`, `bar`, `Select`, `Sheet`, `Icon`) instead of one-off styles.
- **No raw `<select>`.** Every dropdown is `Select` (`shell.tsx`): its choices open in the app's sheet, because a phone's native picker ignores the theme (it shows black in dark mode). **(owner rule)**
- **Colour needs a key.** Wherever colour carries meaning (status pills, bars, the building drawing, timelines), show a `Legend` (`ui.tsx`) next to it, so nobody has to guess what green or amber means. **(owner rule)**
- **Ask before money or anything that can't be undone.** Confirming or denying a payment, paying a lump sum and hiding a page use `ConfirmButton` (`ui.tsx`): a sheet that says what will happen and asks "Are you sure?".
- **List filters live in the URL.** Use the shared `FilterBar` (search, chips, dropdowns, date presets, sort) and `usePaged`; screens don't keep their own filter state.
- **Lint and build clean.** `npm run lint` with no warnings and `npm run build` pass before pushing.

## 12. Checklist before pushing

- [ ] No new table that a column, an existing table or config could cover
- [ ] Entities extend `BaseEntity`; migration is a new `V<n>` file with comments
- [ ] New config keys are validated at startup and tested
- [ ] Every error goes through `ErrorCode` / `ApiException`
- [ ] DTO fields and path variables validated
- [ ] No duplicated helper code; no unused class, DTO or import
- [ ] `@PreAuthorize` on every project-scoped endpoint, plus any per-record "who" rule in the service
- [ ] Every new write records an `AuditLog` entry (tested with `GET /projects/{id}/history`)
- [ ] Tests added; CI green (frontend lint has no warnings)
- [ ] README + "What's Built" doc updated
