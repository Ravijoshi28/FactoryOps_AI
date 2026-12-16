# FactoryOps AI frontend

A Next.js App Router frontend for the FactoryOps industrial maintenance platform.

## Run locally

1. Start the Spring Boot backend in the sibling `demo/` directory. By default it must listen on `http://localhost:8080`.
2. Install frontend dependencies with `npm install`.
3. Copy `.env.example` to `.env.local` if you need a non-default backend address. Set `BACKEND_API_ORIGIN` to the backend origin (for example, `http://localhost:8080`). `NEXT_PUBLIC_API_BASE_URL` should remain `/api/v1` for the same-origin proxy.
4. Run `npm run dev` and open `http://localhost:3000`.

Next.js rewrites `/api/v1/*` to the backend so browser requests and authentication cookies use the frontend origin. This avoids a browser CORS requirement for local development; backend source remains unchanged. Restart Next.js after changing `.env.local`.

## Signup and authentication

- Create an organization and its owner using `POST /api/v1/organizations/register` with organization name, optional industry/address, owner name/email, and a 12–72 character password.
- Registration itself does not issue a session. The frontend then calls `POST /api/v1/auth/login`; successful signup signs in and opens the dashboard. If login fails after registration, the app routes to sign in with the email prefilled.
- Login and refresh return an access token and set HTTP-only access/refresh cookies. The frontend keeps the bearer token in memory, restores sessions via refresh after reload, retries one expired API request, and signs out through the backend.

## Backend API coverage

The frontend is connected to the sibling Spring Boot API for authentication, organizations/employees, machines and sensor readings, incidents, maintenance records, work orders, inventory, and technicians. It uses pageable responses and backend role checks where known; backend authorization remains authoritative.

The backend does not expose dashboard aggregates, push sensor updates, notifications, or help content. Dashboard totals and charts are derived from bounded API results; monitoring polls every 30 seconds. Global search checks up to the first 100 machines and incidents. Notifications are disabled because there is no notification endpoint. Incident diagnosis is fetched from the tenant-scoped diagnosis API and displays its persisted lifecycle and result; the detail page polls while diagnosis is pending or processing.

## Frontend phases

- Phase 1: responsive shell, navigation, and design tokens.
- Phase 2: signup, login, session refresh/logout, protected routes, and API foundation.
- Phase 3: dashboard summaries/charts and machine management.
- Phase 4: sensor monitoring with bounded history and polling.
- Phase 5: incident management and diagnosis availability state.
- Phase 6: maintenance, work orders, inventory, and technician workflows.
- Phase 7: organization settings and employee management.
