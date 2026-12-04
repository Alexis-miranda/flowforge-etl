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

### API security tests

`flowforge-api/src/test/java/com/flowforge/etl/api/ApiSecurityTest.java` includes MVC security tests for:

- Unauthenticated execution-history access is rejected (401).
- VIEWER can read execution history.
- VIEWER cannot submit an execution (403).
- VIEWER cannot upload a CSV (403).
- VIEWER cannot list or create users (403).
- ADMIN can list and create users.
- ADMIN can read execution history.

These are controller/security-slice tests using mocked authenticated principals. They verify role enforcement at the MVC boundary; they are not a substitute for end-to-end authentication against a real PostgreSQL user table.

## Local verification recorded during development

The following results were reported from the developer's local environment:

| Scenario | Input | Observed result |
| --- | --- | --- |
| Mixed CSV | 8 data rows: 6 valid, 2 invalid | `PARTIAL_SUCCESS`; 6 accepted and 2 rejected. |
| Larger mixed CSV | 100 data rows: 60 valid, 40 invalid | Accepted/rejected split matched the input. |
| All-invalid CSV | 100 invalid rows | No valid business rows; rejected-row path exercised. |
| Header-only CSV | Header with no data rows | Extraction failed; no normal Cash load completed. |
| Invalid/missing header | CSV without a valid required header | Extraction failed. |

Additional local verification reported:

- `mvn -pl flowforge-api -am clean verify` completed with `BUILD SUCCESS` after the Spring Boot 4.2.0 and Spring Security test updates.
- The API started with Spring Boot 4.2.0 and connected to local PostgreSQL after RabbitMQ was started.
- Unauthenticated `GET /api/executions` returned HTTP 401.
- The initial ADMIN account existed in PostgreSQL and an authenticated dashboard login was completed.
- An additional user was created successfully through the dashboard user-management screen.

These are developer-reported local results, not independently reproducible CI artifacts attached to this document.

## CI evidence and limits

The Maven workflow is configured for SQL Server/RabbitMQ verification, PostgreSQL verification and frontend compilation. A prior workflow run (#46255200779) passed before the final Spring Boot 4.2.0 upgrade. That earlier result must not be treated as proof that the latest branch head passed.

At the time this document was written, a successful workflow run for the current PR #47 head was not independently confirmed. Check the latest Actions checks on the exact commit before merging.

## Remaining validation checklist

- [ ] Run full root-level `mvn --batch-mode clean verify` on the current branch head.
- [ ] Run `npm run build` from `frontend` on the current branch head.
- [ ] Exercise ADMIN and VIEWER logins in the browser.
- [ ] Verify VIEWER can read executions, steps, accepted Cash records and rejected records.
- [ ] Verify VIEWER is denied CSV upload, execution submission and user administration.
- [ ] Verify ADMIN can create both roles and enable/disable accounts.
- [ ] Verify the API rejects disabling the last enabled ADMIN.
- [ ] Verify a disabled user's credentials no longer authenticate.
- [ ] Run command-line checks for 401, 403, 202, validation errors and user-management responses.
- [ ] Run a complete dashboard upload → outbox → RabbitMQ → worker → PostgreSQL → dashboard scenario and record the execution ID and output artifact hash.
- [ ] Exercise worker restart, retry, lease expiry and dead-letter behavior with controlled test data.
- [ ] Review the current CI run after the Spring Boot 4.2.0 upgrade.

## Test-data safety

Run tests against disposable or dedicated development databases. Do not run cleanup commands against the developer's local `data/` directory or remove CSVs/backups as part of routine verification. Never commit credentials, real CSVs or production records.
