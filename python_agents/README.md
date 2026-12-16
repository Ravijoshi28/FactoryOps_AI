# FactoryOps document ingestion and retrieval

Phase 2 adds a local PDF ingestion path and a reusable Python retrieval interface backed by SQLite by default, with optional Zilliz Cloud support. Spring Boot and its PostgreSQL database remain the business-data source of truth; document chunks and embeddings live in the configured local SQLite database or Zilliz collection.

This repository has no machine-document API, metadata entity, object store, or document-upload event producer, so PDFs are supplied manually from `documents/input` for now. The document RabbitMQ consumer is ready for a future `document.uploaded` event producer; it accepts file metadata and a path relative to the configured local root, never a PDF body. The incident and document workers use SQLite retrieval by default, so starting them does not require a hosted vector database.

## Setup

Copy `python_agents/.env.example` to `python_agents/.env`, set the same RabbitMQ connection values as the backend, and install the Python dependencies:

```powershell
python -m pip install -r python_agents\requirements.txt
```

Zilliz is the default backend. It uses the `sentence-transformers/all-MiniLM-L6-v2` model (384 dimensions); its weights download on first use. Set `EMBEDDING_MODEL` and `EMBEDDING_DIMENSIONS` together when changing that model. For local development without hosted credentials, set `DOCUMENT_VECTOR_BACKEND=local` to store passage vectors in `documents/factoryops_vectors.sqlite3` using deterministic feature hashing. If Sentence Transformers cannot import (for example, if Windows Application Control blocks its compiled `regex` DLL), ingestion and diagnosis log a warning and fall back to local SQLite retrieval.

The selected store keeps a deterministic chunk key, document/organization/machine IDs, type/name, page range, text, JSON metadata, and a 384-dimensional vector. Both backends apply organization and machine filters before ranking with cosine similarity. SQLite initializes itself locally; Zilliz creates and validates its configured collection on first connection.

## Ingest a PDF manually

Place the PDF under `python_agents/documents/input`. From the `python_agents` directory:

```powershell
python -m documents.cli ingest --file pump-manual.pdf --document-id manual-100 --organization-id 10 --machine-id 20 --document-type MACHINE_MANUAL --document-name "Pump 100 service manual"
```

Omit `--machine-id` for an organization-wide document. Extraction is page-aware; image-only/scanned PDFs raise an OCR-required error rather than being indexed as empty text. OCR itself is not implemented in this phase. Chunks use configurable overlap and are staged to a temporary file before replacement so the full vector set is not kept in memory.

## Retrieve passages

The internal `DocumentRetrievalService` is intended for future Python agents. A CLI is provided for manual verification:

```powershell
python -m documents.cli retrieve --organization-id 10 --machine-id 20 --query "pump bearing lubrication interval" --limit 5 --document-type MACHINE_MANUAL
```

Search always filters by organization and by the requested machine plus organization-wide documents. It never searches other machines. Returned passages contain the stored document name/ID, page range, type, metadata, and similarity score; no citations are fabricated.

## RabbitMQ document event

Run the consumer from `python_agents` with `python document_consumer.py`. It declares separate durable `factoryops.documents`, `factoryops.documents.retry`, and `factoryops.documents.dlq` queues, bound using `document.uploaded`. It retries failed processing through the shared retry exchange and acknowledges only after vector replacement succeeds. Example metadata event:

```json
{
  "schemaVersion": 1,
  "documentId": "manual-100",
  "organizationId": 10,
  "machineId": 20,
  "documentType": "MACHINE_MANUAL",
  "documentName": "Pump 100 service manual",
  "filePath": "pump-manual.pdf"
}
```

The path must resolve inside `DOCUMENT_STORAGE_ROOT`. No backend event producer or document status endpoint currently exists, so manual CLI ingestion is the runnable path until the backend has a document workflow.

Run the unit tests from the repository root with:

```powershell
python -m unittest discover -s python_agents -p "test_*.py"
```

## Phase 3: diagnosis agent

`diagnosis.agent` builds a LangGraph with Analyze Incident, Retrieve Context, Diagnose Fault, Validate Diagnosis, and Finalize Diagnosis nodes. The typed incident context and Pydantic result models live in `diagnosis.models`; LLM prompts are isolated in `diagnosis.prompts`. The graph evaluates readings only against supplied operating limits, queries the existing `DocumentRetrievalService` with incident organization and machine IDs, caps evidence size, and permits one broader retrieval retry and one structured-output retry. Final causes must cite IDs in the evidence catalog. Invalid output returns `INSUFFICIENT_EVIDENCE`; provider/network errors propagate to the caller for retry handling. Every result requires human approval.

Configure `DIAGNOSIS_LLM_MODEL` and `OPENAI_API_KEY` in the local `python_agents/.env` (or the existing `demo/.env` environment), then provide a JSON file matching `IncidentContext` and run from `python_agents`:

```powershell
python -m diagnosis.cli path\to\incident-context.json
```

The context must contain a server-verified incident and machine, including operating limits and optional maintenance history. The CLI searches the configured document store and emits the structured diagnosis JSON. It does not write a diagnosis to the backend.

### Phase 4: incident diagnosis workflow

The production incident consumer now runs the existing graph. It validates the Rabbit event, asks Spring Boot for authoritative context, cross-checks event incident/organization/machine IDs, runs tenant-filtered local or Zilliz retrieval and the configured LLM, persists the validated result through Spring Boot, then records the event in its SQLite inbox and acknowledges it. Failures are republished through the existing delayed retry queue; exhausted or permanent failures are sent to the existing DLQ and reported to Spring Boot as `FAILED`. Correlation IDs travel in Rabbit metadata and backend request headers. Backend idempotency handles the crash window after persistence but before Rabbit acknowledgement/local inbox commit.

Spring API contracts:

- `GET /api/v1/internal/diagnosis/incidents/{incidentId}/context` with `X-Service-Token` returns incident description/severity/time, the closest stored sensor reading at or before detection, machine specifications and operating limits, recent maintenance, and `alreadyProcessed`. Organization is always derived from the persisted incident.
- `POST /api/v1/internal/diagnosis/incidents/{incidentId}/diagnoses` with `X-Service-Token` accepts the graph's structured diagnosis JSON. The backend checks association, enums, status/cause consistency, approval, bounded lists, and idempotency before storing an immutable version.
- `POST /api/v1/internal/diagnosis/incidents/{incidentId}/failure` records a terminal failure after retry exhaustion.
- Authenticated tenant users read `GET /api/v1/incidents/{incidentId}/diagnosis`; existing incident responses also include `diagnosisStatus`.

Set the same strong random `DIAGNOSIS_SERVICE_TOKEN` in the repository root `.env` and `python_agents/.env`. In Python's local `.env`, also set `DIAGNOSIS_BACKEND_URL`, `DIAGNOSIS_LLM_MODEL`, and `OPENAI_API_KEY`; keep all secrets out of source control. Use HTTPS or a private trusted network outside local development. The agent always sets `requiresHumanApproval=true`, so persisted results enter `REQUIRES_REVIEW`. Old `PENDING` or `PROCESSING` states are marked `FAILED` after 15 minutes.

The migration is `demo/src/main/resources/db/migration/V1__incident_diagnosis.sql`. Hibernate defaults to non-destructive `update` for local upgrades; apply the SQL migration as part of production deployment. The diagnosis panel reads only persisted backend data and polls incident/diagnosis state every five seconds while pending or processing.

Tests cover the graph, backend request authentication/parsing, event-context tenant mismatch, existing duplicate delivery behavior, persistence idempotency, and user tenant isolation. The sample manual graph test uses a fake retriever and mocked LLM. A live broker + PostgreSQL + Zilliz + LLM end-to-end run still requires those services and credentials to be configured.
