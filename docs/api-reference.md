# REST API reference

The Spring Boot API accepts Cash execution requests, persists them in PostgreSQL and dispatches pending outbox messages to RabbitMQ. The API accepts work; the separate Cash worker executes ETL steps.

Default local base URL: `http://127.0.0.1:8080`.

## Configuration

Required environment variables:

- `FLOWFORGE_DB_JDBC_URL`
- `FLOWFORGE_DB_USER`
- `FLOWFORGE_DB_PASSWORD`

The API does not connect to RabbitMQ. It writes execution requests to the PostgreSQL outbox; the worker publishes and consumes them (see [local setup](development/local-setup.md)).

The API uses PostgreSQL and applies the Flyway migrations in `flowforge-infra-postgres/src/main/resources/db/migration/postgresql` on startup, including the application-user table. See [PostgreSQL setup](postgresql/README.md).

Initial administrator bootstrap variables (required only when the database has no ADMIN):

- `FLOWFORGE_ADMIN_USERNAME`
- `FLOWFORGE_ADMIN_PASSWORD` (at least 12 characters)

| Variable | Default |
| --- | --- |
| `FLOWFORGE_API_HOST` | `127.0.0.1` |
| `FLOWFORGE_API_PORT` | `8080` |
| `FLOWFORGE_UPLOAD_DIR` | `data/uploads` |
| `FLOWFORGE_OUTPUT_DIR` | `data/output` |
| `FLOWFORGE_BACK_OFFICE_CODE` | `BNYM` |

## Endpoints

All routes below require HTTP Basic authentication. CORS preflight (`OPTIONS`) is permitted. Controllers are thin: each one calls an application use case (`SearchExecutions`, `GetExecutionStatistics`, `ListPipelines`, `SubmitExecution`) or an API service.

| Method and path | Access | Purpose |
| --- | --- | --- |
| `GET /api/auth/me` | Authenticated | Current username and roles. |
| `GET /api/executions?status&pipeline&from&to&page=0&size=20` | ADMIN, VIEWER | Execution history, newest request first, as a page (`items`, `page`, `size`, `totalItems`). `size` is 1–100; `from`/`to` are ISO-8601 instants on the request time. |
| `GET /api/executions/statistics?from&to` | ADMIN, VIEWER | Counts by status and pipeline, record totals and rejection rate. |
| `GET /api/executions/{id}` | ADMIN, VIEWER | Request/execution status. |
| `GET /api/executions/{id}/steps` | ADMIN, VIEWER | Persisted step states. |
| `GET /api/executions/{id}/records?kind=accepted\|rejected` | ADMIN, VIEWER | Accepted or rejected Cash records (with rejection reasons). |
| `POST /api/uploads` | ADMIN | Upload a raw CSV body and queue a Cash execution. `202 Accepted` with `Location: /api/executions/{id}`. Limit `FLOWFORGE_MAX_UPLOAD_BYTES` (default and maximum 25 MiB). `409` if identical content was already loaded. |
| `GET /api/pipelines` | ADMIN, VIEWER | Pipelines this deployment can run, their parameters and latest execution. |
| `GET /api/pipelines/{type}` | ADMIN, VIEWER | One pipeline. |
| `GET /api/system/info` | ADMIN, VIEWER | Version and build time, database availability, outbox backlog (pending requests, age of the oldest, running executions), upload limits. |
| `GET /api/sources` | ADMIN, VIEWER | Registered Cash sources. |
| `POST /api/sources`, `PATCH /api/sources/**` | ADMIN | Register or change a source. |
| `GET /api/front/receipts?limit=25` | ADMIN, VIEWER | List synthetic FRONT receiver acknowledgements. |
| `GET /api/front/receipts/{acknowledgementId}` | ADMIN, VIEWER | Read one acknowledgement and its processing details. |
| `GET /api/front/receipts/{acknowledgementId}/file` | ADMIN, VIEWER | Download the exact published CSV bytes; includes `X-Content-SHA256`. |
| `POST /api/front/receipts` | ADMIN | Submit a published Cash output artifact to the simulated FRONT receiver; idempotent per source file and SHA-256. |
| `GET /api/users` | ADMIN | List user accounts. |
| `POST /api/users` | ADMIN | Create an ADMIN or VIEWER account. `201 Created`. |
| `PATCH /api/users/{username}/enabled` | ADMIN | Enable or disable an account (`{"enabled": false}`). |
| `PATCH /api/users/{username}` | ADMIN | Change the role (`{"role": "VIEWER"}`). |
| `PUT /api/users/{username}/password` | ADMIN, or the user themself | Change a password (`{"password": "..."}`). `204 No Content`. |

Unknown routes and unsupported methods are denied by the security filter chain. The former `cash-records` and `rejected-records` routes were replaced by `records?kind=`. `POST /api/executions` was removed: executions are created only by uploading a file, so the API never queues a request pointing at a path it did not write.

The authorization matrix above is tested row by row in `ApiSecurityTest`.

## Errors

Errors use RFC 9457 Problem Details (`application/problem+json`): `status`, `title`, `detail` (the human-readable message), `instance`.

| Status | When |
| --- | --- |
| 400 | Invalid parameter, filter, body or file name; empty file. |
| 401 / 403 | Not authenticated / role not allowed. |
| 404 | Unknown execution, pipeline or user. |
| 409 | Duplicate username; change that would leave no enabled ADMIN; uploaded CSV content already loaded. |
| 413 | Upload over 25 MiB. |
| 500 | Unexpected failure. The cause is logged; the response only says an internal error occurred. |

## Upload a CSV

`POST /api/uploads` accepts the raw CSV bytes. Supply the URL-encoded original filename in `X-File-Name` and use `Content-Type: text/csv`; `X-Source-Code` optionally selects a registered source (delimiter, header, back-office code). The endpoint rejects empty files, non-CSV/invalid filenames and bodies larger than the configured limit (`FLOWFORGE_MAX_UPLOAD_BYTES`, at most 25 MiB). Duplicates are detected by content: the API computes the body's SHA-256 and answers `409 Conflict` if load control already holds that hash. The pipeline's file identifier (`sourceFile`) is the uploaded name plus the first eight hex digits of the hash (`cash.csv` → `cash.1a2b3c4d.csv`), so two different files with the same name are both accepted. The worker re-computes the hash and load control's unique index on it is the authoritative check (two identical uploads sent at the same moment both pass the API check; the second fails in the worker). It stores the file under `FLOWFORGE_UPLOAD_DIR`, then queues a Cash request through the `SubmitExecution` use case, which checks the pipeline's required parameters. If queuing fails, the stored file is deleted.

The API and worker must share the same path (for example, a common local directory or mounted volume). The current implementation writes to the API host filesystem; it is not object storage.

## Status semantics

- `QUEUED`: request and outbox message have been accepted and persisted.
- `DISPATCHED`: the worker's outbox dispatcher published it and RabbitMQ confirmed it, but the worker has not yet created the execution snapshot.
- `RUNNING`, `SUCCEEDED`, `PARTIAL_SUCCESS`, `FAILED`: the execution's own state once the worker starts it.
- An execution whose worker stopped mid-run is closed as `FAILED` with an explanatory `errorMessage` when the request is redelivered (see architecture.md).

A request that is dead-lettered before the worker creates an execution snapshot may remain visible as `DISPATCHED`; durable terminal consumer/DLQ outcome tracking is future work.

## Authentication and authorization

Spring Security uses stateless HTTP Basic authentication. User credentials are checked against PostgreSQL table `flowforge_app_user`; passwords are stored as BCrypt hashes (work factor 12). The dashboard keeps the Basic authorization header in memory and asks the user to sign in again after a browser refresh.

| Role | Permissions |
| --- | --- |
| `ADMIN` | Read execution/Cash data, upload CSVs (which queues executions), manage sources and users. |
| `VIEWER` | Read execution history, statistics, pipelines, system info, steps and Cash records; change their own password. |

The first ADMIN is bootstrapped only when no ADMIN exists. There is no default account/password. Configure the bootstrap variables before the first startup. Creating a user requires a username of 3–100 allowed characters, a password of at least 12 characters and role `ADMIN` or `VIEWER`. The API prevents disabling or demoting the last enabled ADMIN; it locks the ADMIN rows while checking, so two concurrent requests cannot each remove one of the last two. The frontend additionally prevents the signed-in user from disabling their own account; direct API self-disable is not separately prohibited when another enabled ADMIN exists.

Example (run locally; do not place real passwords in shell history):

```bash
curl -u "$FLOWFORGE_ADMIN_USERNAME:$FLOWFORGE_ADMIN_PASSWORD" \
  -H 'Content-Type: application/json' \
  -d '{"username":"viewer1","password":"replace-with-a-unique-12-char-password","role":"VIEWER"}' \
  http://127.0.0.1:8080/api/users
```

## Security and operational limits

- The API binds to `127.0.0.1` by default and CORS is restricted to local Vite development origins.
- HTTP Basic over plain HTTP is suitable only for loopback/local development. Use HTTPS before any network exposure.
- CORS is not an authentication boundary.
- The API only writes requests to the outbox; the worker dispatches them, claiming rows atomically so several workers can run the dispatcher.
- Uploaded files are retained; define cleanup/retention before handling sensitive or production data.
- Use a shared filesystem or replace path-based upload handoff with object storage for distributed deployment.
- This API is not production-hardened.


### FRONT receipt operations

- `GET /api/front/receipts?limit=25`: list recent simulated FRONT acknowledgements.
- `GET /api/front/receipts/{acknowledgementId}`: retrieve one acknowledgement in detail.
- `GET /api/front/receipts/{acknowledgementId}/file`: download the exact published CSV bytes associated with the acknowledgement. The response includes an `X-Content-SHA256` header.
- `POST /api/front/receipts`: submit a previously published output to the simulated receiver (ADMIN only).

Receipt listing, detail, and downloads are available to ADMIN and VIEWER. Submission is restricted to ADMIN.
