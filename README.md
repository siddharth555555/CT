# CT — Construction Tracker

A tracker that links homeowners, contractors, material dealers, architects and engineers over WhatsApp, so owners get verified proof of what was delivered, used and paid for.

## Repository layout

| Folder | What it is | Stack |
| --- | --- | --- |
| `backend/` | API and WhatsApp integration | Java 21, Spring Boot 4.1, Maven |
| `frontend/` | Web app: phone screens and desktop dashboard | React 19, TypeScript, Vite |

## Backend

Requires Java 21, Maven 3.9+ and Docker (for local Postgres).

```bash
cd backend
docker compose up -d                                   # Postgres on localhost:5432 (db/user/password: ct)
export APP_JWT_SECRET="change-me-to-a-random-string-of-32-plus-chars"
mvn spring-boot:run                                    # run
mvn verify                                             # build and test (uses in-memory H2)
```

Environment variables: `APP_JWT_SECRET` (required, 32+ chars), `DB_URL`, `DB_USER`, `DB_PASSWORD`, `DB_POOL_SIZE` (default 5),
`DB_POOL_MIN_IDLE` (default 0), `DB_POOL_IDLE_TIMEOUT_MS` (default 60000), `DB_STARTUP_WAIT_MS` (default 60000), `PORT` (default 8080), `APP_CORS_ORIGINS` (browser origins allowed to call the API, comma-separated, `*` wildcard
allowed; empty = same origin only, as in local dev behind the Vite proxy).

**Attachment storage** (photos and PDFs). Default `APP_STORAGE_TYPE=local`: files go to `APP_STORAGE_DIR`
(default `./data/files`, git-ignored). For hosting, `APP_STORAGE_TYPE=s3` with any S3-compatible bucket:
`APP_S3_BUCKET` (required), `APP_S3_ENDPOINT` (empty for AWS; set for Cloudflare R2, MinIO, Railway buckets),
`APP_S3_REGION` (default `us-east-1`; `auto` for R2), `APP_S3_ACCESS_KEY` / `APP_S3_SECRET_KEY` (empty = AWS default
credentials), `APP_S3_PATH_STYLE=true` for MinIO. The bucket stays private: files are only served through the API.

**Login codes (OTP by SMS).** `APP_OTP_PROVIDER` picks who sends them, and can be switched at any time with a
restart:
- `dummy` (default, dev and tests): sends nothing; the code is always `auth.dummy-otp` from app_config (123456).
  Startup logs a warning. Never use it where real people log in.
- `messagecentral` (production): [Message Central VerifyNow](https://messagecentral.com/product/verify-now/api)
  creates the code, texts it from its own sender (no DLT template of ours) and checks it. Needs
  `MSGCENTRAL_CUSTOMER_ID` (Console > Developer Guide > API Credentials > Customer ID) and `MSGCENTRAL_AUTH_TOKEN`
  (same page, Generate Auth Token). Set both as env vars on the server only; the app won't start if either is missing.
  `MSGCENTRAL_BASE_URL` defaults to `https://cpaas.messagecentral.com`.
- Adding another (MSG91, Firebase): one class implementing `otp/OtpProvider` with
  `@ConditionalOnProperty(name = "app.otp.provider", havingValue = "<name>")`, its env vars, then set `APP_OTP_PROVIDER`.

**Browser push** (phone and laptop alerts when the app is closed): `APP_PUSH_PROVIDER=dummy` (default) only keeps
the in-app bell; `vapid` also sends web push. It needs `APP_VAPID_PUBLIC_KEY`, `APP_VAPID_PRIVATE_KEY` (a key pair made
once, e.g. `npx web-push generate-vapid-keys`) and `APP_VAPID_SUBJECT` (`mailto:` or `https:` contact). Server env only.
No SMS is sent for orders or payments: SMS is only for the login code.

Behind a hosting proxy, `APP_FORWARD_HEADERS` (default `native`) reads the client IP from `X-Forwarded-For` for the
per-IP code limit; set `NONE` if the app faces the internet directly.

**One command to check everything locally:** `./backend/local-check.sh`. It starts Postgres, runs all tests,
then starts the app on real Postgres, checks `/health` and a login, lints and builds the frontend, and stops everything
(Postgres included) at the end.

**Memory caps for local runs:** Postgres container 512 MB / 1 CPU (`docker-compose.yml`), Maven 512 MB
(`.mvn/jvm.config`), test JVM 512 MB and `spring-boot:run` app 512 MB (`pom.xml`). Stop Postgres with
`docker compose down` (add `-v` to also wipe its data).

### Auth (sign up or log in with phone + code by SMS)

Sign up and log in are separate. Log in needs only the number and code; sign up also takes a name.

```bash
# Step 1: text a code (dummy provider: nothing is sent, the code is 123456).
# purpose LOGIN needs an account (else 404 ACCOUNT_NOT_FOUND); SIGNUP needs a number that hasn't joined
# (else 409 ACCOUNT_EXISTS). Either refusal sends no SMS.
curl -X POST localhost:8080/auth/otp/send -H 'Content-Type: application/json' \
  -d '{"phone":"9876543210","purpose":"SIGNUP"}'
# -> {"codeLength":6,"resendInSeconds":60,"expiresInMinutes":10}

# Step 2a: new number: sign up with a name
curl -X POST localhost:8080/auth/signup -H 'Content-Type: application/json' \
  -d '{"name":"Siddharth","phone":"9876543210","otp":"123456"}'
# Step 2b: existing number (purpose LOGIN in step 1): log in
curl -X POST localhost:8080/auth/login -H 'Content-Type: application/json' \
  -d '{"phone":"9876543210","otp":"123456"}'
# -> {"token":"...","expiresAt":"...","user":{...}}

curl localhost:8080/me -H "Authorization: Bearer $TOKEN"
curl -X PUT localhost:8080/me -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"name":"Siddharth"}'
```

Someone invited by phone (added to a site, never logged in) already has an account: they can log in, or sign up
to set their own name (it replaces the inviter's). If they log in with no name, the app asks for one (`PUT /me`).
The send step tells whether a number has an account; the per-IP send limit caps how many numbers anyone can probe.

Code limits (all in app_config, `otp.*`): one send per phone every `otp.resend-seconds` (60, else
`OTP_RESEND_TOO_SOON`); `otp.max-sends-per-hour` per phone (5), `otp.max-sends-per-ip-hour` per IP (20) and
`otp.max-sends-per-hour-all` for the whole app (200, protects SMS credit), else `OTP_LIMIT_REACHED`; a code works once,
for `otp.expiry-minutes` (10, else `OTP_EXPIRED`), with `otp.max-attempts` wrong tries (5, then
`OTP_TOO_MANY_ATTEMPTS` until a new code is sent). Provider down or token rejected: `OTP_SEND_FAILED` (502).

| Endpoint | Who |
| --- | --- |
| `GET /health`, `POST /auth/otp/send`, `POST /auth/signup`, `POST /auth/login` | Public |
| `POST /auth/logout-all`, `GET /me`, `PUT /me` (own name) | Any logged-in user |
| `POST /projects`, `GET /projects` | Any logged-in user. The creator becomes OWNER, or with `myRole: CONTRACTOR` the contractor and site lead (`siteLead`), with the owner invited by `ownerPhone` if given. Stage plan from `planSource`: `STANDARD` (default), `TEMPLATE` + `planTemplate` (one of the caller's templates, `TEMPLATE_NOT_FOUND`), `SITE` + `planFromProjectId` (a copy of a site the caller is on, else `PROJECT_NOT_FOUND`), `EMPTY` (only HANDOVER); missing name or site = `PLAN_SOURCE_REQUIRED`. The response's `planName` says which ("Standard", the template's name, "Copy of <site>", "Empty") |
| `GET /projects/{id}` | Members with `VIEW_PROJECT`: full details + attributes |
| `PUT /projects/{id}` | Members with `EDIT_PROJECT` (OWNER, site lead): replaces all details |
| `GET /projects/{id}/members` | Members with `VIEW_PROJECT`; `joined` is false until the person logs in once (invited) |
| `POST /projects/{id}/members`, `DELETE /projects/{id}/members/{memberId}` | Members with `MANAGE_MEMBERS` (OWNER, site lead). Only an owner adds or removes an owner (unless the site has none yet) or removes the site lead |
| `GET /projects/{id}/suppliers` | Members with `VIEW_PROJECT` |
| `POST /projects/{id}/suppliers`, `DELETE /projects/{id}/suppliers/{supplierId}` | Members with `MANAGE_SUPPLIERS` (OWNER, CONTRACTOR); family viewers, architects, engineers and supervisors only see suppliers |
| `GET /me/stage-templates` | Any logged-in user: their own stage templates `{name, projectType, stages}` |
| `PUT /me/stage-templates/{name}`, `DELETE ...` | Rename (`{name}`, `TEMPLATE_EXISTS` if taken) or delete one of your templates; sites built from it don't change |
| `GET /me/supplier` | A logged-in supplier: their projects (name only) and all items merged |
| `POST /projects/{id}/start` | `START_PROJECT` (OWNER, ENGINEER, SUPERVISOR, CONTRACTOR): site work begins, ACTIVE |
| `GET /projects/{id}/stages` | `VIEW_PROJECT`: the plan (exists from project creation) |
| `PUT .../stages/{stageId}` | `UPDATE_STAGE`, and the caller must be OWNER or the stage's own role. HANDOVER marked DONE makes the site COMPLETED (history: PROJECT COMPLETED); a completed site takes no stage moves, daily logs, orders or trucks (`PROJECT_COMPLETED`), payments still go in. An owner or site lead can set it back to ACTIVE with `PUT /projects/{id}` |
| `POST .../stages/{stageId}/sign-off` | `SIGN_OFF`, and the caller's role must be the stage's sign-off role |
| `PUT .../stages/{stageId}/plan` | `EDIT_PROJECT`: planned start / end |
| `POST .../stages` | `EDIT_PROJECT` (owner or site lead): add a stage of the site's own. Body `{name, role, signoffRole?, waitDays, floor?, afterStageId?}`; code `CUSTOM_<n>`, phase of the stage before it. Not after HANDOVER (`STAGE_AFTER_HANDOVER`); role and sign-off role not VIEWER or SUPPLIER (`INVALID_STAGE_ROLE`) |
| `PUT .../stages/{stageId}/details` | `EDIT_PROJECT`: name, role, sign-off role, wait days (same body). A DONE stage only takes a new name (`INVALID_STAGE_STATE`); a new sign-off role clears a sign-off already given |
| `DELETE .../stages/{stageId}` | `EDIT_PROJECT`: remove from this site's plan = status SKIPPED (nothing deleted). Only NOT_STARTED (`STAGE_HAS_PROGRESS`), not HANDOVER, not while a payment term other than declined / withdrawn is tied to it (`STAGE_HAS_PAYMENT`). Skipped stages take no status change, photos or new payment terms |
| `POST .../stages/save-as-template` | `EDIT_PROJECT`: save this site's plan as the caller's template `{name}` (201; `TEMPLATE_EXISTS` if the caller already has that name). Kept: once-per-site stages, per-floor stages from the ground floor (they repeat for the new site's floors), names, roles, checks, waits, order, removed stages (come in SKIPPED). Not kept: status, dates, sign-offs |
| `POST .../stages/{stageId}/restore` | `EDIT_PROJECT`: SKIPPED back to NOT_STARTED |
| `POST .../stages/{stageId}/move-up`, `/move-down` | `EDIT_PROJECT`: swap with the nearest stage that isn't skipped; HANDOVER stays last (`STAGE_AFTER_HANDOVER`) |
| `POST /projects/{id}/milestones` | `PROPOSE_TERMS`: owner or the payee proposes (round 1) |
| `POST .../milestones/{id}/counter` / `accept` / `decline` | `PROPOSE_TERMS`: the side answering the current round; counter = changed terms, the next round |
| `POST .../milestones/{id}/withdraw` | `PROPOSE_TERMS`: the side that sent the current round |
| `GET /projects/{id}/milestones[/{id}]`, `.../{id}/rounds` | `VIEW_PROJECT`; each shows amount, paid, balance; rounds = every version with a note |
| `POST /projects/{id}/agreements`, `.../{id}/counter` / `accept` / `decline` / `withdraw` | `PROPOSE_TERMS`, same turn rules as milestones |
| `GET /projects/{id}/agreements[/{id}]`, `.../{id}/rounds` | `VIEW_PROJECT` |
| `POST .../milestones/{id}/request` / `approve` / `reject` | `REQUEST_MILESTONE` (payee only) / `APPROVE_MILESTONE` (owner) |
| `POST /projects/{id}/orders` / `.../cancel` | `PLACE_ORDER` (OWNER, CONTRACTOR) |
| `GET /projects/{id}/orders[/{orderId}]` | `VIEW_ORDERS`; a supplier sees only their own orders |
| `POST .../orders/{id}/accept` / `reject` | `RESPOND_ORDER` (supplier, OWNER), or whoever placed it while the supplier isn't on the app |
| `POST /projects/{id}/deliveries` | `RECORD_DELIVERY`: a truck logged as it arrives with no order before (`supplierId`, `item`, `unit`, `rate`, `delivery`); makes an accepted one-line order and the truck |
| `POST .../orders/{id}/lines/{lineId}/delivery` | `RECORD_DELIVERY`: one truck (`quantity`, `deliveredOn`, optional `latitude` + `longitude`, optional bill) |
| `PUT .../orders/{id}/lines/{lineId}/bill` | `RECORD_DELIVERY`: `billNo`, `billDate`, `billAmount` (₹, GST included); an amount only by whoever sees the order's rates |
| `PUT .../orders/{id}/deliveries/{deliveryId}` | `RECORD_DELIVERY`: recount one truck (`quantity`); it goes back to RECORDED. Not once confirmed |
| `POST .../orders/{id}/deliveries/{deliveryId}/confirm` / `dispute` | `CONFIRM_DELIVERY` (OWNER, SUPERVISOR): check one truck. Confirming needs at least one photo of the truck (`TRUCK_PHOTO_REQUIRED`). The OWNER can also `dispute` a truck already CONFIRMED (reject it): it goes back to DISPUTED and out of confirmed stock; history action REJECTED |
| `GET /projects/{id}/stock` | `VIEW_PROJECT`: ordered / delivered / confirmed (confirmed trucks) / used / inStock (delivered minus used) per item |
| `PUT /projects/{id}/daily-logs/{date}` | `LOG_WORK` (CONTRACTOR): save the whole day's "used today" log |
| `GET /projects/{id}/daily-logs[/{date}]` | `VIEW_PROJECT`: past days (paged) or one day |
| `POST .../daily-logs/{date}/attachments` | `LOG_WORK`: site photo for a logged day that is still open |
| `GET /projects/{id}/alerts` | `VIEW_PROJECT`: open mismatches (used more than delivered, disputed truck, truck unchecked too long, bill above delivered value) |
| `GET /projects/{id}/summary?date=` | `VIEW_PROJECT`: one day on site (today by default); payments only of the caller's own money side |
| `POST /projects/{id}/payments` / `GET` | `RECORD_PAYMENT` (OWNER, CONTRACTOR) / `VIEW_PAYMENTS` or `RECORD_PAYMENT`. Each side pays and sees only its own money (see below) |
| `GET /projects/{id}/history` | `VIEW_HISTORY` (OWNER): every change, newest first; filters `target` (several, comma-separated), `targetId` |
| `POST .../orders/{id}/lines/{lineId}/attachments` | The bill's photo or PDF. `RECORD_DELIVERY` or `RESPOND_ORDER`; a supplier only on their own orders |
| `POST .../orders/{id}/deliveries/{deliveryId}/attachments` | A truck's photo. Same access as bills |
| `POST .../stages/{stageId}/attachments` | `UPDATE_STAGE` or `SIGN_OFF`, and the caller must be OWNER, the stage's role or its sign-off role |
| `POST .../milestones/{id}/attachments` | `REQUEST_MILESTONE`, payee only (proof for the payment request) |
| `GET /projects/{id}/attachments/{aid}/file` | Whoever can see the item: `VIEW_ORDERS` (own orders for a supplier) or `VIEW_PROJECT` |
| `DELETE /projects/{id}/attachments/{aid}` | The uploader only, while the item is open (vault documents never lock) |
| `POST /projects/{id}/documents` | `UPLOAD_DOCUMENTS` (OWNER, CONTRACTOR, ARCHITECT, ENGINEER): add to the site's document vault, or a new version with `replaces` |
| `GET /projects/{id}/documents` | `VIEW_PROJECT`: search the vault (paged); filters `category` (several), `uploadedBy`, `allVersions` |
| `GET /projects/{id}/documents/{did}/versions` | `VIEW_PROJECT`: every version of a document, newest first |
| `PUT /projects/{id}/documents/{did}` | `UPLOAD_DOCUMENTS`, uploader only: title, category, notes, visibility |

Non-members get `404` for a project; members without the permission get `403`.

**Negotiated terms.** Agreements (contracts) and milestones (payment terms) go back and forth between the owner
side and one party: one side proposes, the other accepts (final, locked), declines, or sends back changes (the next
round); the sender may withdraw until it's answered. Every round is kept in `terms_round` with a note on what changed.

**Lists** (`orders`, `payments`, `milestones`, `agreements`, `daily-logs`, `history`, `documents`) are filtered and paged on the server and return
`{items, total, page, size, sum}` (`sum` = total amount of all matches, on payments). Common parameters:
`q` (search), `from` / `to` (yyyy-mm-dd, India dates, both included), `sort=newest|oldest`, `page` (from 0),
`size` (1 to 200, default 20). Own filters: orders `status`, `supplierId`, `unchecked`; payments `mode`, `kind`,
`orderId`, `milestoneId`; milestones `status`, `payeeUserId`, `waiting`; agreements `status`, `partyUserId`, `waiting`;
daily logs `item` (dates filter on the log's day); documents `category`, `uploadedBy`, `allVersions`
(`status` and `kind` take several values, comma-separated). Example:
`GET /projects/1/orders?q=cement&status=PLACED,ACCEPTED&from=2026-12-01&to=2026-12-31&sort=oldest`.

**Attachments** (photo proof). Uploads are multipart with one `file` part and return the attachment
(`id, purpose, fileName, contentType, sizeBytes, uploadedBy, uploadedAt`). Trucks (deliveries), order lines (bills),
stages, milestones and daily logs list theirs in an `attachments` field. The type is read from the file's bytes (JPEG, PNG, WebP, PDF); size and count limits
are in config. Files lock (`ATTACHMENT_LOCKED`) once the item is settled: a truck's photos when the site confirms it,
any order file when the order is rejected or cancelled, stage photos when the stage is DONE, payment proof unless the
milestone is AGREED, REQUESTED or REJECTED. Removing hides the row; the file is kept.

**Document vault.** Each site keeps its papers (sanction plan, drawings, structural drawings, agreements, soil report,
bills, warranties) in one searchable list. A document is an `attachment` with purpose `DOCUMENT` on the project itself.
Upload is multipart: a `file` part plus form fields `title`, `category` (config `document.categories`), `notes`
(optional), `visibility` (`EVERYONE` or `ONLY_ME`) and `replaces` (optional: the document this is a new version of).
It returns `{id, title, category, notes, visibility, revision, replacesId, latest, fileName, contentType, sizeBytes,
uploadedBy, uploadedByName, uploadedAt, updatedAt}`. Search `q` matches title, file name and notes; the date range is on
upload time. A new version gets revision + 1 and the old one drops out of the list (`allVersions=true` or `/versions`
shows it); only the latest can be replaced (`DOCUMENT_REPLACED`), and removing the newest brings the one before back.
`ONLY_ME` documents (e.g. the contractor's own dealer bills) are seen by their uploader alone, not even the owner: for
anyone else they are `ATTACHMENT_NOT_FOUND`, and the history records them only as "private document". Suppliers never
see the vault. Size limit `document.max-mb` (default 25); same file types as other attachments.

**Daily log** (F18). One log per project per day: `{items: [{item, unit, quantity}], note}`, sent whole each time
(it replaces the day). Only while the project is ACTIVE, and only for today and the last `daily-log.edit-days` days
(`DAILY_LOG_CLOSED`); the day's photos lock with the same window. Items and units come from config, each once per day
(`DUPLICATE_LOG_ITEM`); a day needs an item or a note (`DAILY_LOG_EMPTY`). Usage feeds stock (`used`, `inStock`).

**Deliveries and bills** (F16, F14). Each delivery is one truck (`delivery` row) with its own photos, optional GPS
location and the site's check: RECORDED, then CONFIRMED or DISPUTED. A disputed truck can be recounted, which sends it back
to RECORDED; nothing is overwritten silently, because the history keeps the old and new count. The order line keeps the
total (`deliveredQty`) and shows a status worked out from its trucks (PENDING with none, DISPUTED if any is, else
RECORDED if any waits, else CONFIRMED). The bill (number, date, amount) stays on the line; `billAboveDelivered` is true
when the bill asks for more than delivered x rate (rates include GST). Orders show `billed` (sum of bill amounts) to
whoever sees the money.

**Alerts and daily summary** (F23, F24) are worked out on each request from stored data, nothing extra is saved.
Alerts: `OVERUSED` (logged use beyond deliveries), `DELIVERY_DISPUTED` (a disputed truck), `DELIVERY_UNCONFIRMED` (a truck
not checked within `alerts.unconfirmed-days`), `BILL_ABOVE_DELIVERED` (`amount` = how many rupees too much). The summary
has the day's log, trucks, stage changes, payments and open alerts. In the app for now; WhatsApp delivery comes later.

**History** (F05). Every change (projects, people, suppliers, stages, terms, orders, trucks, bills, payments, files, daily
logs) adds an `audit_event` row in the same transaction: who, when, what kind of record and which one, the action, and a
short detail such as `quantity 120 -> 90`. Rows are never changed or deleted. Only the owner reads it.

**Invites** (F02). Someone added by phone exists before they log in; `joined` stays false on members and suppliers
until their first login (`app_user.first_login_at`). The app gives the owner a button that opens WhatsApp on their own
phone with the invite ready to send (a `wa.me` link, no WhatsApp Business account needed).

**Contractor-first sites.** A contractor can set a site up himself (`myRole: CONTRACTOR`): he stays CONTRACTOR, so he
keeps the daily log, and as site lead (`project_member.site_lead`) also gets the permissions in config `rbac.lead`
(add people, edit the site). A truck can be logged as it arrives (`POST /projects/{id}/deliveries`), with no order before.

**Whose money** (`MoneyAccess`). Each order has `boughtBy`: OWNER, or CONTRACTOR for orders from the contractor's side on
labour + material and turnkey jobs (`contract_type`). Only the buyer's side (and the supplier) sees a contractor-bought
order's rates, bill amount, bill files and payments, and only the buyer pays an order. Owner-bought orders show their
rates to every member, as before. Payment terms are paid by the owner; their payee may record a payment he received.
The ledger and the summary show each side only its own money.

**Suppliers** (dealer / agent / dalal) are not members. They're shared across projects by phone, can be just a contact,
and are linked to a user when someone logs in with that phone. On projects they're linked to they get the
`SUPPLIER` role's permissions (no `VIEW_PROJECT`). Adding a supplier again merges the new items into that project's list.

### Errors

Every error uses one shape, with codes, statuses and messages defined only in `common/ErrorCode.java`:

```json
{
  "status": 400,
  "title": "Bad Request",
  "detail": "Some fields are missing or invalid",
  "instance": "/auth/login",
  "code": "VALIDATION_FAILED",
  "errors": ["otp must be 4 to 8 digits"]
}
```

Clients should branch on `code`, not on the message. `errors` appears only for validation failures. Security errors (401/403) use the same format and codes.

### Supplier pages, marketplace and two-way payments

Suppliers sign up like anyone else and make their own page; CT staff don't list them. A page goes live as soon as
it's complete (business name, city, at least one delivery pincode or citywide, at least one catalog item); a CT admin
can hide a fake page. Owners and contractors browse the marketplace (logged in only; an owner with no sites can browse
too). A pure supplier and site team members (architect, engineer, supervisor, viewer) don't see it
(`MARKET_NOT_AVAILABLE`). A supplier who is also a contractor browses as the contractor.

**Payments need the supplier's word.** A payment to a supplier on the app is `PENDING` until the supplier says
"I got it" (`CONFIRMED`) or "Didn't get it" (`NOT_RECEIVED`, can still be confirmed later). Only confirmed money counts
as paid; `money.pending` shows the rest. A supplier who is only a contact (never logged in) can't answer, so their
payments are confirmed at once ("Supplier has no account"). The supplier can also enter money they got (a receipt);
the buyer confirms it (it becomes a confirmed payment) or rejects it. Overpaying counts pending money too
(`OVERPAYMENT`).

**Dealer accounts.** Each buyer side (owner or contractor) sees one account per supplier across all their sites:
delivered, paid (confirmed), waiting, due. A lump sum is split over that supplier's orders, oldest first, up to what's
payable, one payment per order with a shared `batchId`. Old dues from before CT go in as an opening balance (an order
marked `opening`, outside stock, alerts and sales). A statement link (`/#/statement/<token>`) opens without a login for
`statement.link-days` days (30) and can be printed.

**Orders** take a wanted date (`expectedOn`) and an exact item name per line (`itemName`, e.g. "UltraTech PPC"); the
supplier can set the date when accepting; a late order shows `late` and raises `ORDER_LATE`. The supplier sees the
site's address and phone only after accepting. After a delivery the buyer can rate the supplier (1 to 5 stars and a
comment, one per order, can be changed); the supplier can reply once.

**Alerts.** Order, delivery, payment, receipt and review events go to the people concerned as in-app notifications
(the bell, `#/alerts`) and, when set up, browser push (see Auth above for the env vars). Nothing goes by SMS.

| Endpoint | Who |
| --- | --- |
| `GET /me/home` | Any logged-in user: what their home screen shows (sites with spend and pending, supplier panel, market and admin flags, unread alerts) |
| `GET /categories` | Any logged-in user: the categories with labels |
| `POST /me/supplier`, `GET/PUT /me/supplier/profile` | Start, read or fill one's own supplier page (pincodes 6 digits) |
| `POST/PUT/DELETE /me/supplier/listings[/{id}]` | Own catalog items: category, own name, unit, rate, min quantity (`INVALID_SUPPLY_ITEM` for an unknown category) |
| `POST /me/supplier/publish` / `unpublish` | Go live (`PROFILE_INCOMPLETE` with what's missing) or come off the marketplace |
| `GET /me/supplier/payments?state=`, `/tally`, `/sales?by=category\|item\|site\|month&from&to`, `/reviews`, `POST .../reviews/{id}/reply` | The supplier's money to accept, per-site tally, sales (CT orders only), reviews |
| `GET /market/suppliers?q&category&projectId&sort`, `GET /market/suppliers/{id}` | Owners and contractors: live pages, with `deliversHere` for the chosen site; the phone shows only once the supplier is on one of your sites |
| `POST /projects/{id}/market/suppliers/{sid}/add` | `MANAGE_SUPPLIERS`: add a marketplace supplier to a site |
| `POST /market/suppliers/{id}/report` | Owners and contractors: report a fake page |
| `POST /projects/{id}/orders/{oid}/accept` | Body may carry `expectedOn` |
| `POST /projects/{id}/payments/{pid}/confirm` / `not-received` | The supplier of that order only |
| `POST /projects/{id}/orders/{oid}/receipts`, `GET /projects/{id}/receipts`, `POST .../receipts/{rid}/confirm` / `reject` | Supplier enters money got; the buyer side decides |
| `POST /projects/{id}/suppliers/{sid}/opening-balance` | `RECORD_PAYMENT`: old dues |
| `GET/PUT /projects/{id}/orders/{oid}/review` | The buyer side, after a delivery |
| `GET /me/dealers[/{sid}]`, `POST /me/dealers/{sid}/lump-sum`, `POST /me/dealers/{sid}/statement` | Owners and contractors: dealer accounts |
| `GET /statements/{token}` | Public until the link expires (`STATEMENT_NOT_FOUND`) |
| `GET /me/notifications`, `/unread-count`, `POST .../{id}/read`, `/read-all` | Own alerts |
| `GET /me/push-key`, `POST/DELETE /me/push-subscriptions` | Browser push (key is null when not set up) |
| `POST /admin/categories`, `GET /admin/suppliers`, `POST /admin/suppliers/{id}/hide` / `unhide`, `GET /admin/reports`, `GET /admin/audit` | CT admins (phones in config `platform.admins`) |

New tables (`V21`): `supplier_delivery_area`, `catalog_item`, `payment_ack`, `payment_receipt`, `statement_link`,
`supplier_review`, `supplier_report`, `notification`, `push_subscription`; new columns on `supplier` (page details,
`listed_at`, `hidden_at`), `purchase_order` (`expected_on`, `opening`), `order_line` (`item_name`), `payment`
(`batch_id`). Supplier pages and admin actions are logged in `audit_event` with no project (the platform log).

### Data model

All tables extend `BaseEntity` (`id`, `created_at`, `updated_at`, `created_by`, `updated_by`, `version`):

- `app_user`: phone (unique), name, token_version, first_login_at (null = invited, not joined)
- `project`: name, project_type, contract_type, budget, status, start_date, target_end_date; display-only details in `project_attribute` (keys from config `project.attributes`)
- `project_member`: project, user, role, site_lead (set the site up as its contractor), removed_at (one row per person per project)
- `supplier`: phone, name, user (null until they log in); shared across projects
- `project_supplier`: project, supplier, removed_at; items in `project_supplier_item`
- `stage_template`: the standard plan per project type (phase, code, order, floor cycle, role, sign-off role, wait days; `owner_user_id` NULL), and people's own saved templates (`owner_user_id` + `template_name`, plus the stage's `name` and `skipped`). Custom per-floor stages get floor cycles from 1000
- `project.plan_name`: what the site's stage plan was set up from (shown on Stages)
- `project_stage`: project, phase, stage_code, name, floor, seq, role, sign-off role, wait days, status (NOT_STARTED / IN_PROGRESS / DONE / SKIPPED), dates, planned dates, signed off by/at. Built when the project is created (standard plan, a template, a copy of a site, or empty) and follows `floors` / type, repeating the site's own ground-floor pattern (custom per-floor stages too), but keeps the site's own changes: added stages (`name` set, code `CUSTOM_<n>`), renames, skips and order
- `milestone`: project, payee, stage (optional), title, amount, terms text, round_no, status, proposed / agreed / requested / decided by + at
- `agreement`: project, party, title, terms text, amount (optional), round_no, status, proposed / agreed / decided by + at
- `terms_round`: one row per round of a milestone OR an agreement: round_no, title, amount, stage, terms, note; `created_by` = who sent it
- `purchase_order`: project, supplier, status, bought_by (OWNER/CONTRACTOR), notes
- `order_line`: item, unit, quantity, rate, delivered_qty (total of its trucks), bill_no, bill_date, bill_amount
- `delivery`: one truck on an order line: quantity, delivered_on, status (RECORDED/CONFIRMED/DISPUTED), checked by/at, latitude, longitude
- `payment`: project, order OR milestone, amount, paid_on, mode, kind (ADVANCE/PART/FINAL), reference, note
- `daily_log`: project, log_date (unique per project), note; `daily_log_item`: item, unit, quantity (value list of the log)
- `attachment`: project, purpose (DELIVERY/BILL/SIGN_OFF/PAYMENT_REQUEST/DAILY_LOG/DOCUMENT), exactly one of delivery / order_line / stage / milestone / daily_log (matching the purpose; none for DOCUMENT), file_name, content_type, size_bytes, storage_key, removed_at; vault documents only: title, category, notes, visibility (EVERYONE/ONLY_ME), revision, replaces_id (older version), replaced_at (set while a newer version exists)
- `audit_event`: project, target (kind of record), target_id, action, detail; who and when are `created_by` / `created_at`. Only added, never changed
- `app_config`: config_key, config_value, description
- `otp_challenge`: one row per phone that asked for a code: provider, verification_ref (the provider's id for the
  current code; null once used), sent_at, expires_at, failed_attempts, window_start + sends_in_window (hourly limit)

### Config and permissions (`app_config` table)

Roles, permissions, the dummy OTP, login code limits (`otp.*`, see Auth), token lifetime and public paths live in `app_config` (seeded by migrations `V2` to `V21`). List values are comma-separated, e.g. `rbac.role.SUPPLIER = RECORD_DELIVERY`, `supply.items = CEMENT,SAND,...`, `project.attributes = ADDRESS,CITY,...`, `supply.units`, `payment.modes`, `attachment.types` (allowed file types), `attachment.max-mb` (1 to 50, default 10), `attachment.max-per-item` (default 10), `document.categories` (vault categories), `document.max-mb` (1 to 50, default 25), `daily-log.edit-days` (0 to 7, default 1: today and yesterday),
`alerts.unconfirmed-days` (1 to 30, default 2), `rbac.lead` (extra permissions of a site lead), `supply.item-labels` (shown name of each category), `platform.admins` (CT admin phones, empty by default), `statement.link-days` (default 30). Stage plans are in the `stage_template` table.

- Nothing is cached: values are read from the table on every use, so edits apply immediately.
- Every row is validated at startup; the app won't start if any are wrong.
- If a row is broken while running, unknown permissions grant nothing.

### Code layout

| Package | Contents |
| --- | --- |
| `common` | `BaseEntity`, auditing, `ErrorCode` + error handling, phone normalisation |
| `config` | `app_config` entity and `ConfigService` |
| `security` | JWT issue/verify, security filter chain, current user |
| `rbac` | `Role`, `Permission`, `ProjectAccess` (the `@access.can` check) |
| `user` | Users, login, `/me` (`dto/` for requests and responses) |
| `otp` | Login codes: `OtpProvider` (`DummyOtpProvider`, `MessageCentralOtpProvider`), `OtpService` (send and check, limits), `IpSendLimiter` |
| `project` | Projects and members (`dto/` for requests and responses) |
| `supplier` | Suppliers and project linking |
| `stage` | Stage templates and project stage plans (stage tracker) |
| `terms` | `Negotiable` (shared round rules), `TermsRound`, `TermsSides` (whose turn) |
| `milestone` | Payment milestones (payment terms) |
| `agreement` | Agreements (contracts) |
| `order` | Orders, lines (bills), deliveries (one per truck), stock |
| `payment` | Payment ledger and paid/balance summaries |
| `attachment` | Photos and PDFs on order lines, stages, milestones and daily logs; the site's document vault (`DocumentService`); `FileStorage` (local folder or S3) |
| `dailylog` | The contractor's daily "used today" log |
| `report` | Mismatch alerts and the daily owner summary (computed, no tables) |
| `audit` | The project history: `AuditLog.record(...)` called by every service write, `Changes` for "old -> new" details |
| `supplier` (page) | `SupplierPageService`: own page, catalog, delivery pincodes, publish |
| `market` | Marketplace search, supplier page for buyers, add to site, report |
| `review` | Ratings and replies |
| `account` | Dealer accounts, lump sum, statement links, supplier tally and sales |
| `notify` | In-app notifications and browser push (`PushSender`: dummy or VAPID) |
| `admin` | CT admin: categories, hide / unhide pages, reports, platform log |
| `home` | `GET /me/home`: what each person's home screen shows |

## Frontend

Requires Node.js 22+. No UI libraries: React, `fetch` and a small hash router.

```bash
cd frontend
npm install
npm run dev     # http://localhost:5173 ; /api/* is proxied to the backend on :8080 (set CT_API to change)
npm run build   # production build into dist/
npm run lint
```

**Run everything with demo data:** `./scripts/run-local.sh start` (or double-click `scripts/start-local.command`)
starts Postgres, the backend and the frontend with memory capped, loads demo data through the API
(`scripts/seed-demo.mjs`, skipped if already loaded) and prints the logins. Open http://localhost:5173, OTP `123456`.
Owner `98765 43210`, contractor `98111 11111`, architect `98222 22222`, engineer `98333 33333`,
supervisor `98444 44444`, supplier `98555 55555`, a second supplier `98777 77777` (Shree Tiles), CT admin
`98000 00009` (run-local.sh puts it in `platform.admins` in the local database only). Stop with `./scripts/run-local.sh stop` (or `stop-local.command`).
The layout is one app, styled after the design prototype (navy `#14213D` and amber `#FCA311`, Anek Latin, the "Frame" logo).
Below 900 px (phone): a top bar with the logo and a site dropdown, and five bottom tabs (Overview, Daily log, Stages,
Material, Money; Docs and History are linked from the overview). From 900 px (laptop): a navy sidebar with the logo,
the site dropdown and every page of the site, and cards side by side.

| Route | Screen | Backend calls |
| --- | --- | --- |
| (no login) | Log in (number, then SMS code) or Sign up (name, number, code), with a switch between them; an unknown number on Log in offers "Sign up with this number" and a joined number on Sign up offers "Log in"; an invited person with no name is asked for one once | `POST /auth/otp/send`, `/auth/login`, `/auth/signup`, `PUT /me` |
| `#/` | Your sites as cards with a status; "New site" opens a sheet that asks contractor or owner first, and where the stages come from (standard plan, one of my templates, copy another site, start empty) | `GET/POST /projects`, `GET /me/stage-templates` |
| `#/p/:id` | Overview: two big buttons ("Log today's material" for the contractor, "Truck arrived" for roles that record trucks, which opens a sheet), building progress drawn by floor with the stage in progress, "Needs you" with alerts, "Today on site" (any day), money with a paid bar and four figures, people with initials and "Invited, not joined yet" plus a WhatsApp invite button; links to Documents and History | project, stages, milestones, orders, members, suppliers, payments, alerts, summary |
| `#/p/:id/log?date=` | Daily log: a − / number / + stepper per item on site with what's left, a warning when the number is more than the stock, "something else", note, site photos; past days beside it on a laptop | daily-logs, stock, suppliers, attachments |
| `#/p/:id/stages[/:stageId]` | Stage plan: progress bar, the stage in progress, one card per phase with status pills, "Not needed on this site" (skipped) with Bring back, "Set up from" the plan name, a colour key; owner or site lead: Add a stage (sheet), Arrange or remove (move up / down, remove), and Save as template (sheet that also renames or deletes your templates). One stage with its gates (sign-off, wait days), start / sign off / mark done, Edit stage / Remove from plan, photos for the check | `GET/PUT /stages`, `POST /sign-off`, add / details / remove / restore / move, attachments |
| `#/p/:id/orders[/:orderId]` | Stock as bars with about how many days are left at the last week's use (from the daily log); "Truck arrived" sheet; orders with status pills; place an order; per line each truck with photos, where it was recorded, confirm (once it has a photo) / dispute / fix the count, and the owner's Reject on a confirmed truck; record a truck (adds the phone's location if allowed); bill details with amount and a "too high" warning, bill files; billed / paid / balance; record a payment | orders, stock, daily-logs, payments, attachments |
| `#/p/:id/docs` | Document vault: search, category chips, older versions, dates; add a document (owner, contractor, architect, engineer) with "everyone" or "only me"; open, see versions, upload a new version, edit details, remove | documents, attachments |
| `#/p/:id/history` | Owner only: every change with who and when; filter by kind of record, search, dates | history |
| `#/p/:id/money?view=` | Contract type in words, paid bar, four figures; then payment terms (a timeline: green paid, amber asked, navy approved, proof photo count), agreements and the ledger, each with search, filters, dates and "Show more" | project, agreements, milestones, payments |
| `#/p/:id/agreements/:aid`, `#/p/:id/terms/:mid` | Current terms, whose turn, accept / suggest changes / decline / withdraw, every round with changed lines highlighted; payment terms add proof of work, ask, approve, pay | agreements or milestones, rounds |
| `#/supplier` | Supplier's own orders across sites; accept or turn down; record deliveries | `GET /me/supplier`, orders |
| `#/` (home) | Per role: owner and contractor see sites with spend and money waiting, a "Find suppliers" card and dealer accounts; a supplier sees new orders, deliveries, money to accept and their page; site team sees only their sites; a CT admin gets an admin card; someone with nothing can start "I sell material" | `GET /me/home` |
| `#/alerts` | The bell: alerts, mark read, turn on phone alerts (browser push) | notifications, push |
| `#/market[/:id]` | Find suppliers: search, category, site (shows who delivers there), sort; a page with items, rates, reviews, add to site, report | market |
| `#/dealers[/:sid]` | Dealer accounts: totals, orders and payments, pay one lump sum, old dues, share a 30-day statement link | dealers |
| `#/supplier/page`, `/payments`, `/sales`, `/reviews` | The supplier's page and catalog (publish), money to accept ("I got it" / "Didn't get it", each asks "Are you sure?"), sales by category / item / site / month, reviews with a reply | supplier |
| `#/admin` | CT admin: supplier pages (hide / unhide), reports, categories, platform log | admin |
| `#/statement/:token` | Public, printable dealer statement (no login); one card per order on a phone, a table on a laptop and in print | `GET /statements/{token}` |

On a phone, pages outside a site (home, find suppliers, dealer accounts, a supplier's own pages, CT admin) get bottom
tabs with the same links as the laptop sidebar, up to five; inside a site the five site tabs show instead.

Code layout (`frontend/src`): `api.ts` (all endpoints and types, one error type carrying the backend `code`),
`format.ts` (₹ and date formats, names for codes), `rules.ts` (stage readiness, whose turn on terms, round diffs,
"Needs you" with alerts), `hooks.ts` (route + URL query, load, paged load, action, the shell context: user, sites, open site), `filters.tsx` + `listing.ts` (the one filter
bar: search, chips, dropdowns, date presets, sort; state kept in the URL), `terms.tsx` (round history, answer panel),
`shell.tsx` (logo, line icons, the themed dropdown `Select`: a field that opens its choices in the bottom sheet instead of the phone's native picker; site dropdown, bottom sheet), `truck.tsx` ("Truck arrived" button and sheet), `stageForm.tsx` (add / edit a stage sheet), `templateSheet.tsx` (save as template, rename, delete),
`ui.tsx` (page frame with the phone top bar, bottom tabs, building section, stock bars, `Legend`: the colour key shown wherever colour carries meaning), `attachments.tsx` (photo strip, full view, camera and file
upload), `files.ts` (photos shrink to 1600 px JPEG in the browser before upload; files fetched with the token), `screens/` (one file per screen).
Long lists (orders, payments, terms, agreements, documents) are filtered on the server; the stage plan (about 25 rows) in the browser.
Skipped stages count nowhere (`inPlan` in `rules.ts`): not in progress, the building drawing or the stage pickers.
Buttons follow the backend rules, but the backend still decides; its error message is shown next to the button.

## Hosting

Backend + Postgres + file bucket on [Railway](https://railway.com), frontend on [Vercel](https://vercel.com).
Both deploy from `main` on every push.

- **Backend (Railway service, root `backend/`)** builds `backend/Dockerfile` (Maven build, then a Java 21 JRE image
  running as a non-root user). Railway sets `PORT`; the health check is `GET /health`. Flyway migrates the database on
  startup.
- **Sleeping when idle (Railway serverless).** Required on Railway's Free plan, on for both the backend and Postgres.
  A service sleeps after 5 minutes with no outbound traffic; the next request wakes it (the first one takes about
  20-30 s while the JVM starts and wakes the database). The pool keeps no idle DB connections
  (`DB_POOL_MIN_IDLE=0`, `DB_POOL_IDLE_TIMEOUT_MS=60000`) so open connections don't keep both awake. At startup the
  backend waits up to `DB_STARTUP_WAIT_MS` (default 60000) for a sleeping database to accept connections.
- **Postgres (Railway database, Postgres 18 template).** The backend reads it through reference variables:
  `DB_URL=jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}`,
  `DB_USER=${{Postgres.PGUSER}}`, `DB_PASSWORD=${{Postgres.PGPASSWORD}}`.
- **Files (Railway bucket).** `APP_STORAGE_TYPE=s3`, bucket name, endpoint and keys come from the bucket's reference
  variables, `APP_S3_PATH_STYLE=false`. The bucket is private; files are served only through the API.
- **Frontend (Vercel project, root `frontend/`)** uses `frontend/vercel.json` (Vite build into `dist/`). Its build
  env `VITE_API_URL` is the backend's public URL; the frontend's URLs go into the backend's `APP_CORS_ORIGINS`.
- **Secrets set by hand in the Railway dashboard, never in the repo or chat:** `APP_JWT_SECRET`,
  `MSGCENTRAL_CUSTOMER_ID`, `MSGCENTRAL_AUTH_TOKEN` (with `APP_OTP_PROVIDER=messagecentral`), and for browser push
  `APP_VAPID_PUBLIC_KEY`, `APP_VAPID_PRIVATE_KEY`, `APP_VAPID_SUBJECT` (with `APP_PUSH_PROVIDER=vapid`).
- **CT admins:** set `platform.admins` in the `app_config` table to the admin phone numbers (`+91...`, comma-separated).

## CI

GitHub Actions builds and tests both apps on every push to `main` and on pull requests.

## Status

Backend: login by SMS code (swappable provider: dummy or Message Central, with send and wrong-code limits), projects (set up by the owner or the contractor), people with invited / joined, suppliers, stage plan with gates, agreed payment terms, orders
with per-truck deliveries (location, checks, recounts, or logged on arrival with no order) and bills with amounts,
payments kept by whoever's money it is (owner or contractor, by contract type), photo and PDF attachments (local
or S3 storage), a searchable document vault per site with versions and private papers, the contractor's daily log with stock left, mismatch alerts, a daily owner summary (in the app) and a
full history of changes.
Supplier side: suppliers make their own page and catalog, a logged-in marketplace with delivery pincodes, payments that
count only once the supplier confirms, receipts, dealer accounts with lump sums, old dues and statement links, reviews,
a sales view, in-app alerts with browser push, per-role home screens and a small CT admin.
Frontend: every built backend feature has a screen (phone + desktop). Features get added step by step.
Hosting: backend, Postgres and file bucket on Railway; frontend on Vercel (see Hosting).
