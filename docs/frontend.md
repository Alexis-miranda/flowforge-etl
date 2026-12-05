# Frontend

The dashboard is a React 18 + TypeScript single-page application built with Vite. This page explains how it is organised and why, so that changes stay consistent.

## Structure

```
frontend/src
├── api/                 HTTP only: no React here
│   ├── client.ts        fetch wrapper, credentials, Problem Detail → ApiError
│   ├── endpoints.ts     one function per API call (executionsApi.search, usersApi.setRole, …)
│   └── types.ts         response shapes
├── hooks/
│   └── useApiResource.ts  loading / success / error state for one API call
├── auth/                AuthProvider (who is signed in) and the login screen
├── app/                 theme, language and i18n helpers
├── layout/AppLayout.tsx sidebar, top bar and <Outlet/> for the current page
├── pages/               one component per route
├── features/            larger pieces reused by pages (execution flow, users, sources, FRONT)
├── AppRoutes.tsx        the route table
└── test/                Vitest setup, fetch mock and fixtures
```

## Styling

All colours, radii and fonts are CSS custom properties defined once per theme at the top of `src/styles.css` (`:root` for dark, `:root[data-theme="light"]` for light). Components use only those tokens, so a theme change is a change to the token block, not a search through the stylesheet.

The palette is intentionally restrained, in the style of back-office banking tools: neutral surfaces, a navy sidebar, one blue accent for actions and focus, and muted semantic colours (`--ok`, `--warn`, `--err`, `--info`) used only for state. Numeric table columns are right-aligned with tabular figures (`th.num`/`td.num`). The execution detail dialog has its own stylesheet, `features/executions/ExecutionFlow.css`, built on the same tokens.

## Routes

| URL | View | API calls |
| --- | --- | --- |
| `/` | Overview: 7-day statistics, outbox backlog, latest executions | `GET /api/executions/statistics`, `GET /api/system/info`, `GET /api/executions?size=5` |
| `/pipelines` | Pipeline catalogue with parameters and latest execution | `GET /api/pipelines` |
| `/executions` | Running and recent requests, status tabs, refreshed every 5 s | `GET /api/executions?status&size=50` |
| `/executions/:id` | Execution flow: steps, valid and rejected branches | `GET /api/executions/{id}`, `/steps`, `/records?kind=` |
| `/executions/:id/results` | Accepted and rejected rows with reasons; CSV export of rejections | `GET /api/executions/{id}/records?kind=` |
| `/history` | Filters (status, pipeline, dates) and pagination, kept in the URL | `GET /api/executions?…&page&size=20` |
| `/users` | ADMIN: create, enable/disable, change role | `/api/users` |
| `/sources` | ADMIN: register and enable Back Office sources | `/api/sources` |
| `/front` | Simulated FRONT receipts | `/api/front/receipts` |
| `/settings` | System info (read-only), theme, language, change own password | `GET /api/system/info`, `PUT /api/users/{me}/password` |

## Design decisions

**Why React Router.** Each view needs a URL that survives a reload and can be shared (`/executions/{id}`, `/history?status=FAILED`). A hand-written router would be more code with fewer guarantees. Only `BrowserRouter`, `Routes`, `NavLink` and the URL hooks are used.

**Why an `api/` layer.** Before, every component built its own `fetch` with the `Authorization` header and parsed errors differently. Now:
- components call typed functions (`executionsApi.records(id, 'rejected')`) and never see URLs or headers;
- the Basic credentials live in `client.ts`, not in React state or `localStorage`. A reload signs the user out, as before;
- every error becomes an `ApiError(status, message)` built from the API's Problem Detail (`detail`), so the UI shows the server's message;
- a `401` on a signed-in request (for example, the account was disabled meanwhile) signs the user out.

**Why `useApiResource` and not a data library.** It covers what the views need: a loading state, an error state, a `reload()`, optional polling, and cancellation. Every request gets an `AbortController`; changing the inputs or leaving the page aborts the older request, so a slow response can never overwrite a newer one. If the app later needs a shared cache or background refetching across views, TanStack Query would be the next step; today it would be extra machinery.

**Roles in the UI are a convenience.** Admin-only links and buttons are hidden for VIEWER, and admin pages show a message instead of their content. The API enforces every permission regardless (see `ApiSecurityTest`).

## Tests

`npm test` runs Vitest with jsdom and Testing Library:

- `api/client.test.ts`: credentials, Problem Detail parsing, 401 handling, UTF-8 Basic encoding.
- `hooks/useApiResource.test.ts`: loading → success/error, abort on input change, reload, disabled.
- `features/executions/mapping.test.ts`: API status → dashboard status.
- `pages/HistoryPage.test.ts`: date filters as an inclusive local range; CSV quoting of the rejection export.
- `AppRoutes.test.tsx`: the whole app at a URL with `fetch` mocked: sign-in, VIEWER restrictions, server-side status filter, execution detail through `/records`, results page, history filters, password change, role change, API unreachable.
- `auth/AuthGate.test.tsx`: wrong credentials and API down at login.

The fetch mock (`test/fetchMock.ts`) records every request, so tests assert what the UI sent as well as what it shows.
