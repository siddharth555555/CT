# CT — Construction Tracker

A tracker that links homeowners, contractors, material dealers, architects and engineers over WhatsApp, so owners get verified proof of what was delivered, used and paid for.

## Repository layout

| Folder | What it is | Stack |
| --- | --- | --- |
| `backend/` | API and WhatsApp integration | Java 21, Spring Boot 4.1, Maven |
| `frontend/` | Owner web dashboard | React 19, TypeScript, Vite |

## Backend

Requires Java 21, Maven 3.9+ and Docker (for local Postgres).

```bash
cd backend
docker compose up -d                                   # Postgres on localhost:5432 (db/user/password: ct)
export APP_JWT_SECRET="change-me-to-a-random-string-of-32-plus-chars"
mvn spring-boot:run                                    # run
mvn verify                                             # build and test (uses in-memory H2)
```

Environment variables: `APP_JWT_SECRET` (required, 32+ chars), `DB_URL`, `DB_USER`, `DB_PASSWORD`.

### Auth (dummy OTP for now)

```bash
# Log in: any valid Indian mobile + the dummy OTP from app_config (123456)
curl -X POST localhost:8080/auth/login -H 'Content-Type: application/json' \
  -d '{"phone":"9876543210","otp":"123456","name":"Siddharth"}'
# -> {"token":"...","expiresAt":"...","user":{...}}

curl localhost:8080/me -H "Authorization: Bearer $TOKEN"
```

| Endpoint | Who |
| --- | --- |
| `GET /health`, `POST /auth/login` | Public |
| `POST /auth/logout-all`, `GET /me` | Any logged-in user |
| `POST /projects`, `GET /projects` | Any logged-in user (creator becomes OWNER) |
| `GET /projects/{id}/members` | Members with `VIEW_PROJECT` |
| `POST /projects/{id}/members`, `DELETE /projects/{id}/members/{memberId}` | Members with `MANAGE_MEMBERS` |
| `POST /admin/config/reload` | Platform admins |

Non-members get `404` for a project; members without the permission get `403`.

### Data model

Four tables, all extending `BaseEntity` (`id`, `created_at`, `updated_at`, `created_by`, `updated_by`, `version`):

- `app_user`: phone (unique), name, is_admin, token_version
- `project`: name
- `project_member`: project, user, role, removed_at (one row per person per project)
- `app_config`: config_key, config_value, description

### Config and permissions (`app_config` table)

Roles, permissions, the dummy OTP, token lifetime and public paths live in `app_config` (seeded by `V2__seed_config.sql`). List values are comma-separated, e.g. `rbac.role.DEALER = VIEW_PROJECT,RECORD_DELIVERY`.

- Invalid config stops the app at startup.
- After editing rows, an admin calls `POST /admin/config/reload`; invalid changes are rejected and the old config is kept.
- To make someone an admin: `UPDATE app_user SET is_admin = true WHERE phone = '+919876543210';`

## Frontend

Requires Node.js 22+.

```bash
cd frontend
npm install
npm run dev     # dev server at http://localhost:5173
npm run build   # production build into dist/
npm run lint
```

## CI

GitHub Actions builds and tests both apps on every push to `main` and on pull requests.

## Status

Step 3: dummy-OTP login, JWT auth and config-driven project roles in the backend; frontend is the Vite starter. Features get added step by step.
