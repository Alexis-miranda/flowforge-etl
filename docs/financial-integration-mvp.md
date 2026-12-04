# Financial Integration Simulator — MVP Blueprint

## 1. Product goal

FlowForge is a portfolio-scale financial data integration simulator. It demonstrates how data moves from simulated Back Office sources, through a controlled ETL pipeline, into a simulated FRONT receiver.

It is not a production banking platform and does not connect to real banking systems. All source files, reference data, deliveries and acknowledgements used by the MVP are synthetic.

The first complete business flow is CASH. BROKERS and ACCOUNTS may provide small reference-data capabilities for CASH validation. ISSUER and TRADES remain future extensions.

## 2. Current foundation to preserve

The implementation should reuse the existing Maven modules and capabilities:

- `flowforge-core`: pipeline execution contracts, stages and execution model.
- `flowforge-connectors`: CSV and SFTP connectors.
- `flowforge-infra-postgres`: PostgreSQL adapters and Flyway migrations.
- `flowforge-worker`: worker process and Cash CLIs.
- `flowforge-cash`: CASH-specific extraction, validation, persistence and output.
- `flowforge-application`: outbox dispatch and execution request processing.
- `flowforge-infra-rabbitmq`: RabbitMQ messaging.
- `flowforge-api`: REST API, authentication and operational endpoints.
- `frontend`: operational dashboard.

Do not replace the current pipeline engine, persistence model, RabbitMQ workflow or security implementation without a concrete reason.

## 3. Target MVP flow

1. An operator selects a registered simulated source and uploads a synthetic source file.
2. FlowForge records the source, original filename, content hash, receipt time and a unique ingestion identifier.
3. A source-specific adapter parses the file and maps it to the canonical CASH record.
4. Common and source-specific validation rules classify each record.
5. Accepted records are persisted; rejected records retain their original values and actionable rejection reasons.
6. FlowForge prepares one output artifact for the input file, using the agreed FRONT output contract.
7. The simulated FRONT receiver reads the artifact, validates it and records an ACCEPTED or REJECTED delivery result.
8. The operator can trace the source file, execution, records, output artifact and simulated receiver response from the dashboard.

The exact policies for partial-file acceptance and output contents must be configurable or explicitly decided before implementation. They must not be inferred from the legacy document.

## 4. Source Registry — proposed first capability

A source definition identifies how an incoming file must be interpreted.

Proposed MVP attributes:

| Attribute | Purpose |
|---|---|
| `sourceCode` | Stable code such as `BNYM` or `SPAIN_BO` |
| `displayName` | Human-readable source name |
| `countryCode` | Country associated with the simulated source |
| `functionalArea` | Initially `CASH` |
| `formatCode` | Registered format identifier |
| `fileExtension` | Expected extension, e.g. CSV or TXT |
| `delimiter` | Delimiter when applicable |
| `hasHeader` | Whether the format contains a header |
| `enabled` | Whether new files can be received from the source |

These attributes are a proposed simulator contract, not a claim about the undocumented legacy system.

For the first iteration, source configuration should be small and explicit. Avoid building a generic visual mapping designer or a full workflow designer.

## 5. Canonical CASH record — proposed contract

All source adapters should map their input to one internal model before business validation.

Proposed fields:

- source identifier and ingestion identifier (traceability context);
- account code;
- adjustment identifier;
- currency;
- amount;
- source business date, if present in the input;
- original row number;
- original record payload for diagnostics.

The existing fields `accountCode`, `adjustmentId`, `currency` and `amount` remain the starting point. Additional fields must be justified by actual sample formats and documented as simulator assumptions.

Source adapters should parse and map data; business validation should remain in the CASH domain rather than being duplicated across adapters.

## 6. Reference data

The first reference-data capability should be a small account catalogue used to validate whether an incoming account exists and is enabled.

Account existence validation is a proposed simulator rule and must be explicitly enabled in the MVP configuration. The legacy material mentions account-related data but does not yet define the exact account contract or all correspondence rules.

A broker catalogue and FRONT-to-Back-Office broker mapping are not prerequisites for the first CASH vertical slice. They can be added later if they materially improve the demonstration.

## 7. File identity and idempotency

A filename alone is not a globally safe identity: different sources may legitimately send files with the same name.

The ingestion model should therefore distinguish at least:

- source;
- original filename;
- content SHA-256;
- ingestion identifier;
- receipt timestamp;
- processing status.

The duplicate policy must be explicit. A sensible initial simulator policy is to prevent the same source from ingesting identical content twice, while allowing the same filename with different content. This remains a proposed policy until confirmed.

Do not use an arbitrary combination such as account + amount + date as a financial movement uniqueness key. A business idempotency key requires a defined source contract.

## 8. Simulated FRONT delivery

The first receiver can run inside the same application as a clearly separated simulator component. A separate microservice is not required.

It should:

- receive or load the generated artifact;
- parse the agreed output format;
- validate a small, documented set of receiver rules;
- persist delivery outcome and error details;
- return a simulated acknowledgement with a delivery identifier.

A simulated ACK is not a real external banking acknowledgement. It should be labelled accordingly in the UI and documentation.

## 9. Operational UI

The MVP dashboard should support these operator tasks:

- register and enable/disable simulated sources;
- upload a file for a selected source;
- inspect file receipt and processing status;
- inspect execution stages and record counts;
- inspect rejected records and reasons;
- download generated output and rejection reports;
- submit an artifact to the simulated FRONT;
- inspect receiver acceptance/rejection and simulated ACK;
- view audit history.

ADMIN can perform write operations. VIEWER remains read-only.

## 10. Explicitly out of scope for MVP

- Real Back Office or FRONT connectivity.
- Real bank credentials, customer data or production financial records.
- All countries and all legacy file formats.
- Complete BROKERS, ACCOUNTS, ISSUER and TRADES modules.
- XML integration and real external ACK protocols.
- Microservices, Kubernetes, Kafka or cloud deployment.
- Multi-tenant production security and high availability.

## 11. Decisions to confirm before the relevant implementation

These are business-policy questions, not assumptions to silently encode:

1. **Mixed files:** should valid records be processed while invalid records are rejected (partial success), should the whole file fail, or should this be configurable?
2. **FRONT output:** should the output contain accepted records only, all original records with status, or be configurable?
3. **Account validation:** should CASH validate account existence in the local account catalogue, validate format only, or do both?
4. **Source coverage:** which of the countries/systems in the legacy material actually provide CASH files?
5. **Output contract:** what are the exact columns, delimiter, header and encoding for the simulated FRONT file?

## 12. Delivery sequence

1. Consolidate the current security/PostgreSQL branch and verify it.
2. Add a minimal Source Registry and source-aware file ingestion.
3. Add the first two synthetic CASH format adapters and canonical mapping.
4. Complete CASH validation and reference-account lookup under explicit policies.
5. Complete per-input output artifact and simulated FRONT receiver/ACK.
6. Add operational dashboard actions and end-to-end integration tests.
7. Polish documentation, sample data and portfolio demonstration.

Each delivery should include tests and a runnable demonstration. Do not start the next functional area until the current vertical slice is verified.
