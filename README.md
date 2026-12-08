# CT — Construction Tracker

A tracker that links homeowners, contractors, material dealers, architects and engineers over WhatsApp, so owners get verified proof of what was delivered, used and paid for.

## Repository layout

| Folder | What it is | Stack |
| --- | --- | --- |
| `backend/` | API and WhatsApp integration | Java 21, Spring Boot 4.1, Maven |
| `frontend/` | Owner web dashboard | React 19, TypeScript, Vite |

## Backend

Requires Java 21 and Maven 3.9+.

```bash
cd backend
mvn spring-boot:run   # run
mvn verify            # build and test
```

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

Step 1: backend and frontend starters only. Features get added step by step.
