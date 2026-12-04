# Testing strategy and evidence

This page records what has been exercised and separates automated checks from manual local scenarios. A successful build is not the same as a complete end-to-end production test.

## Automated test coverage in the repository

### Backend

The Maven multi-module build contains unit and integration tests across the core pipeline, the application layer, the Cash workflow, connectors, the PostgreSQL and RabbitMQ adapters, and the worker. The GitHub Actions workflow `.github/workflows/maven.yml` defines:

- PostgreSQL 17 verification: Flyway migrations are applied twice (the second run must be a no-op), then `mvn clean verify` runs every module, including the architecture tests.
- Java 21 Maven verification with `-Psqlserver` against disposable SQL Server and RabbitMQ services, on manual dispatch only (SQL Server is an optional adapter). PostgreSQL tests in that job use Testcontainers.
- Frontend Vitest tests and a Node.js 20 production build.

### Architecture and characterization tests

- `flowforge-architecture-tests`: module-boundary rules (ArchUnit) and a scan for Cash literals in the engine. See [architecture](architecture.md#enforced-boundaries).
- `CashGoldenOutputTest` (flowforge-cash): runs the production extract, validate and prepare steps over a fixed CSV and compares the FRONT payload byte for byte and every rejection reason with recorded files. A failure means business output changed.
- `PostgresFlywayMigrationIntegrationTest` (flowforge-infra-postgres): migrates an empty database and a database built with the former scripts, on throwaway databases.

PostgreSQL integration tests use `PostgresTestDatabase` (flowforge-infra-postgres test jar): the `FLOWFORGE_DB_*` database when those variables are set, otherwise a `postgres:17-alpine` Testcontainers container migrated with Flyway when Docker is available, otherwise they are skipped. Other infrastructure-dependent tests require their corresponding service configuration. Optional SFTP integration tests require a separately configured SFTP test server.

### API tests

- `ApiSecurityTest` (flowforge-api): the authorization matrix. Each row is an endpoint and the status anonymous, VIEWER and ADMIN must get (401/403/2xx), run against the real `SecurityConfiguration` with use cases mocked. It also covers Problem Detail errors (400, 404, 405) and CORS preflights.
- `UserAdministrationServiceIntegrationTest`: user rules on PostgreSQL inside a rolled-back transaction: BCrypt storage, duplicate username (409), password and role validation, and refusing to disable or demote the last enabled ADMIN.
- `CsvUploadServiceTest`: file-name and size checks (400/413), stored file and queued request, and deletion of the stored file when queuing fails.
- `PostgresExecutionQueryRepositoryIntegrationTest` (flowforge-infra-postgres): history paging and filters, statistics and backlog over the outbox and execution tables.

The MVC tests use mocked principals; real authentication against the PostgreSQL user table is covered by the manual run below.

### Frontend

`npm test` in `frontend` runs Vitest (jsdom + Testing Library): the API client, the `useApiResource` hook, status mapping, history filters and CSV export, and whole-app tests that render a route with `fetch` mocked (sign-in, VIEWER restrictions, filters, execution detail, results, password and role changes, API unreachable). See [frontend.md](frontend.md#tests).

## Verification of the architecture refactor (2026-12-04)

Run on the development branch with PostgreSQL 16 locally and RabbitMQ 4.1 in Docker:

- `mvn clean verify` (default profile): 420 tests, 0 failures, 1 skipped (the SFTP test, which needs an SFTP server).
- `npm test`: 35 tests passing; `npm run build` succeeds.
- Packaged API and worker jars against an empty database, driven from the dashboard in Chromium:
  - Upload of the golden input `flowforge-cash/src/test/resources/golden/cash/input.csv` ended `PARTIAL_SUCCESS` with 12 records, 5 accepted and 7 rejected; the rejected rows and their reasons appeared on the results page.
  - The published FRONT file was byte-identical to `expected-front.csv` (SHA-256 `65932ea77693911a8682a3a61ddc5a0dd23710917c7e4342f385909d050b3a8e`).
  - Uploading the same file name again ended `FAILED` with "Cash file has already been loaded".
  - ADMIN and VIEWER signed in; VIEWER did not see Users or Sources and got a notice on `/users`.
- Command line against the same API: a disabled user's credentials returned 401 on `/api/auth/me`; disabling the last enabled ADMIN returned 409.

## Earlier local verification

Reported from the developer's environment before the refactor:

| Scenario | Input | Observed result |
| --- | --- | --- |
| Mixed CSV | 8 data rows: 6 valid, 2 invalid | `PARTIAL_SUCCESS`; 6 accepted and 2 rejected. |
| Larger mixed CSV | 100 data rows: 60 valid, 40 invalid | Accepted/rejected split matched the input. |
| All-invalid CSV | 100 invalid rows | No valid business rows; rejected-row path exercised. |
| Header-only CSV | Header with no data rows | Extraction failed; no normal Cash load completed. |
| Invalid/missing header | CSV without a valid required header | Extraction failed. |

## CI evidence and limits

Check the GitHub Actions run for the exact commit before merging; a green run on an earlier commit is not evidence for a later one.

## Still to validate

- [ ] Exercise worker restart, retry exhaustion, lease expiry and dead-letter routing with controlled test data against real RabbitMQ (the interrupted-execution path is covered by unit tests only).
- [ ] Run the `-Psqlserver` profile against a real SQL Server (manual CI job).
- [ ] Run the SFTP integration test against an SFTP server.
- [ ] Load test: large CSVs and many concurrent uploads.

## Test-data safety

Run tests against disposable or dedicated development databases. Do not run cleanup commands against the developer's local `data/` directory or remove CSVs/backups as part of routine verification. Never commit credentials, real CSVs or production records.
