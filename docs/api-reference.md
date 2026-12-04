# REST API reference

The Spring Boot API accepts Cash execution requests, persists them in PostgreSQL and dispatches pending outbox messages to RabbitMQ. The API accepts work; the separate Cash worker executes ETL steps.

Default local base URL: `http://127.0.0.1:8080`.

## Configuration

Required environment variables:

- `FLOWFORGE_DB_JDBC_URL`
- `FLOWFORGE_DB_USER`
- `FLOWFORGE_DB_PASSWORD`
- `FLOWFORGE_RABBITMQ_URI`

The API uses PostgreSQL and applies the Flyway migrations in `flowforge-infra-postgres/src/main/resources/db/migration/postgresql` on startup, including the application-user table. See [PostgreSQL setup](postgresql/README.md).

Initial administrator bootstrap variables (required only when the database has no ADMIN):

- `FLOWFORGE_ADMIN_USERNAME`
- `FLOWFORGE_ADMIN_PASSWORD` (at least 12 characters)

| Variable | Default |
| --- | --- |
| `FLOWFORGE_API_HOST` | `127.0.0.1` |
| `FLOWFORGE_API_PORT` | `8080` |
| `FLOWFORGE_RABBITMQ_QUEUE` | `flowforge.pipeline.requests` |
| `FLOWFORGE_API_DISPATCH_INTERVAL_MILLIS` | `1000` |
| `FLOWFORGE_API_DISPATCH_BATCH_SIZE` | `50` |
| `FLOWFORGE_API_PUBLISH_CONFIRM_TIMEOUT_MILLIS` | `5000` |
| `FLOWFORGE_UPLOAD_DIR` | `data/uploads` |
| `FLOWFORGE_OUTPUT_DIR` | `data/output` |
| `FLOWFORGE_BACK_OFFICE_CODE` | `BNYM` |

If `FLOWFORGE_RABBITMQ_DEAD_LETTER_EXCHANGE` is configured, use the same value in API and worker so queue declarations match.

## Endpoints

All routes below require HTTP Basic authentication unless explicitly stated. CORS preflight (`OPTIONS`) is permitted.

| Method and path | Access | Purpose |
| --- | --- | --- |
| `GET /api/front/receipts?limit=25` | ADMIN, VIEWER | List synthetic FRONT receiver acknowledgements. |
| `GET /api/front/receipts/{acknowledgementId}` | ADMIN, VIEWER | Read one acknowledgement and its processing details. |
| `GET /api/front/receipts/{acknowledgementId}/file` | ADMIN, VIEWER | Download the exact published CSV bytes; includes `X-Content-SHA256`. |
| `POST /api/front/receipts` | ADMIN | Submit a published Cash output artifact to the simulated FRONT receiver; idempotent per source file and SHA-256. |
| `GET /api/auth/me` | Authenticated | Return current username and roles. |
| `GET /api/executions?limit=25` | ADMIN, VIEWER | List recent executions. Limit defaults to 25 and must be 1–100. |
| `GET /api/executions/{id}` | ADMIN, VIEWER | Read request/execution status. |
| `GET /api/executions/{id}/steps` | ADMIN, VIEWER | Read persisted step states. |
| `GET /api/executions/{id}/cash-records` | ADMIN, VIEWER | Read accepted Cash records. |
| `GET /api/executions/{id}/rejected-records` | ADMIN, VIEWER | Read rejected Cash records. |
| `POST /api/executions` | ADMIN | Submit a Cash execution request. Returns `202 Accepted`. |
| `POST /api/uploads` | ADMIN | Upload a raw CSV body and enqueue a Cash execution. Maximum 25 MiB. |
| `GET /api/users` | ADMIN | List user accounts. |
| `POST /api/users` | ADMIN | Create an ADMIN or VIEWER account. |
| `PATCH /api/users/{username}/enabled` | ADMIN | Enable or disable an account. |

Unknown routes and unsupported methods are denied by the security filter chain.

## Submit an execution

Example request:

```json
{
  "pipelineType": "cash",
  "parameters": {
    "input": "/shared/input.csv",
    "backOfficeCode": "BNYM",
    "outputDirectory": "/shared/output",
    "columns": "accountCode,currency,amount",
    "sourceFile": "batch-2026-11-22.csv"
  }
}
```

Required Cash parameters are `input`, `backOfficeCode` and `outputDirectory`. The input path must be readable by the worker process.

## Upload a CSV

`POST /api/uploads` accepts the raw CSV bytes. Supply the URL-encoded original filename in `X-File-Name` and use `Content-Type: text/csv`. The endpoint rejects empty files, non-CSV/invalid filenames and bodies larger than 25 MiB. It stores the file under `FLOWFORGE_UPLOAD_DIR`, then queues a Cash request.

The API and worker must share the same path (for example, a common local directory or mounted volume). The current implementation writes to the API host filesystem; it is not object storage.

## Status semantics

- `QUEUED`: request and outbox message have been accepted and persisted.
- `DISPATCHED`: RabbitMQ confirmed publication, but the worker may not yet have created the execution snapshot.
- Once the worker starts, execution and step states are available from the persisted execution repositories.

A request that is dead-lettered before the worker creates an execution snapshot may remain visible as `DISPATCHED`; durable terminal consumer/DLQ outcome tracking is future work.

## Authentication and authorization

Spring Security uses stateless HTTP Basic authentication. User credentials are checked against PostgreSQL table `flowforge_app_user`; passwords are stored as BCrypt hashes (work factor 12). The dashboard keeps the Basic authorization header in memory and asks the user to sign in again after a browser refresh.

| Role | Permissions |
| --- | --- |
| `ADMIN` | Read execution/Cash data, upload CSVs, submit executions, list/create/enable/disable users. |
| `VIEWER` | Read execution history, status, steps, accepted Cash records and rejected records. |

The first ADMIN is bootstrapped only when no ADMIN exists. There is no default account/password. Configure the bootstrap variables before the first startup. Creating a user requires a username of 3–100 allowed characters, a password of at least 12 characters and role `ADMIN` or `VIEWER`. The API prevents disabling the last enabled ADMIN. The frontend additionally prevents the signed-in user from disabling their own account; direct API self-disable is not separately prohibited when another enabled ADMIN exists.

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
- The outbox dispatcher is a single-process polling loop; multiple API instances need atomic outbox claiming/leases.
- Uploaded files are retained; define cleanup/retention before handling sensitive or production data.
- Use a shared filesystem or replace path-based upload handoff with object storage for distributed deployment.
- This API is not production-hardened.


### FRONT receipt operations

- `GET /api/front/receipts?limit=25`: list recent simulated FRONT acknowledgements.
- `GET /api/front/receipts/{acknowledgementId}`: retrieve one acknowledgement in detail.
- `GET /api/front/receipts/{acknowledgementId}/file`: download the exact published CSV bytes associated with the acknowledgement. The response includes an `X-Content-SHA256` header.
- `POST /api/front/receipts`: submit a previously published output to the simulated receiver (ADMIN only).

Receipt listing, detail, and downloads are available to ADMIN and VIEWER. Submission is restricted to ADMIN.
