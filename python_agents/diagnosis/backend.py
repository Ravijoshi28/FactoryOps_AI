"""Authenticated Spring Boot integration for diagnosis context and persistence."""
from __future__ import annotations

import logging
from dataclasses import dataclass
from typing import Any

import httpx

from .models import DiagnosisResult, IncidentContext

logger = logging.getLogger("factoryops.diagnosis.backend")


class PermanentBackendError(Exception):
    """A non-retryable backend contract or authorization error."""


class IncidentContextMismatchError(PermanentBackendError):
    """The event identifiers do not match the backend's authoritative context."""


@dataclass(frozen=True)
class ContextResponse:
    context: IncidentContext
    already_processed: bool


class DiagnosisBackendClient:
    def __init__(self, base_url: str, service_token: str, timeout_seconds: float = 10):
        if not base_url.strip() or not service_token.strip():
            raise ValueError("DIAGNOSIS_BACKEND_URL and DIAGNOSIS_SERVICE_TOKEN must be configured")
        if timeout_seconds <= 0:
            raise ValueError("DIAGNOSIS_BACKEND_TIMEOUT_SECONDS must be positive")
        self.base_url = base_url.rstrip("/")
        self.timeout_seconds = timeout_seconds
        self.client = httpx.Client(
            base_url=self.base_url,
            headers={"X-Service-Token": service_token, "Accept": "application/json"},
            timeout=timeout_seconds,
        )

    def fetch_context(self, incident_id: int, correlation_id: str) -> ContextResponse:
        response = self._request("GET", f"/api/v1/internal/diagnosis/incidents/{incident_id}/context",
                                 correlation_id=correlation_id)
        body = response.json()
        if not isinstance(body, dict):
            raise PermanentBackendError("backend context response must be an object")
        already_processed = bool(body.pop("alreadyProcessed", False))
        try:
            context = IncidentContext.model_validate(body)
        except Exception as exc:
            raise PermanentBackendError("backend returned invalid incident context") from exc
        return ContextResponse(context=context, already_processed=already_processed)

    def save_diagnosis(self, incident_id: int, result: DiagnosisResult, correlation_id: str) -> dict[str, Any]:
        response = self._request("POST", f"/api/v1/internal/diagnosis/incidents/{incident_id}/diagnoses",
                                 correlation_id=correlation_id, json=result.to_api_dict())
        return response.json()

    def mark_failed(self, incident_id: int, failure_code: str, correlation_id: str) -> None:
        self._request("POST", f"/api/v1/internal/diagnosis/incidents/{incident_id}/failure",
                      correlation_id=correlation_id, json={"failureCode": failure_code[:80]})

    def _request(self, method: str, path: str, correlation_id: str, **kwargs) -> httpx.Response:
        try:
            response = self.client.request(method, path, headers={"X-Correlation-ID": correlation_id}, **kwargs)
        except httpx.TimeoutException as exc:
            raise TimeoutError("backend request timed out") from exc
        except httpx.TransportError as exc:
            raise ConnectionError("backend request failed") from exc
        if response.status_code in {408, 425, 429} or response.status_code >= 500:
            raise ConnectionError(f"backend transient failure status={response.status_code}")
        if response.is_error:
            raise PermanentBackendError(f"backend rejected diagnosis request status={response.status_code}")
        return response

    def close(self) -> None:
        self.client.close()


class DiagnosisProcessor:
    """Fetch authoritative backend context, run the existing graph, and persist it."""
    def __init__(self, backend: DiagnosisBackendClient, retrieval, model, settings):
        from .agent import build_diagnosis_graph
        self.backend = backend
        self.graph = build_diagnosis_graph(retrieval, model, settings)

    def process(self, event: dict[str, Any], correlation_id: str) -> None:
        incident_id = event["incidentId"]
        fetched = self.backend.fetch_context(incident_id, correlation_id)
        context = fetched.context
        if (context.incident_id != incident_id
                or context.organization_id != event["organizationId"]
                or context.machine_id != event["machineId"]):
            raise IncidentContextMismatchError("event and server-verified incident context do not match")
        if fetched.already_processed:
            logger.info("Diagnosis already persisted incidentId=%s correlationId=%s", incident_id, correlation_id)
            return
        state = self.graph.invoke({"context": context, "correlation_id": correlation_id})
        result: DiagnosisResult = state["final_diagnosis"]
        self.backend.save_diagnosis(incident_id, result, correlation_id)
        logger.info("Diagnosis persisted incidentId=%s status=%s correlationId=%s",
                    incident_id, result.status, correlation_id)

    def mark_failed(self, incident_id: int, failure_code: str, correlation_id: str) -> None:
        self.backend.mark_failed(incident_id, failure_code, correlation_id)


def create_live_processor(worker_settings=None):
    """Build local document retrieval and configured LLM clients for the worker."""
    import os

    from documents.config import DocumentSettings
    from documents.embeddings import FeatureHashEmbeddingProvider, SentenceTransformerProvider
    from documents.local_vector_store import SQLiteVectorStore
    from documents.retrieval import DocumentRetrievalService

    from .config import DiagnosisSettings
    from .llm import create_diagnosis_model

    backend = DiagnosisBackendClient(
        worker_settings.backend_url if worker_settings else os.getenv("DIAGNOSIS_BACKEND_URL", "http://localhost:8080"),
        os.getenv("DIAGNOSIS_SERVICE_TOKEN", ""),
        worker_settings.backend_timeout_seconds if worker_settings
        else float(os.getenv("DIAGNOSIS_BACKEND_TIMEOUT_SECONDS", "10")),
    )
    docs = DocumentSettings()
    if docs.vector_backend in {"local", "sqlite"}:
        embeddings = FeatureHashEmbeddingProvider(docs.embedding_dimensions)
        store = SQLiteVectorStore(docs.local_vector_db, docs.embedding_dimensions)
    elif docs.vector_backend == "zilliz":
        try:
            embeddings = SentenceTransformerProvider(docs.embedding_model, docs.embedding_dimensions)
        except (ImportError, RuntimeError, OSError) as exc:
            import logging
            logging.getLogger("factoryops.diagnosis.backend").warning(
                "Transformer embeddings unavailable (%s); using local SQLite retrieval", exc)
            embeddings = FeatureHashEmbeddingProvider(docs.embedding_dimensions)
            store = SQLiteVectorStore(docs.local_vector_db, docs.embedding_dimensions)
        else:
            from documents.vector_store import ZillizVectorStore
            store = ZillizVectorStore(docs.zilliz_uri, docs.token, docs.collection, docs.embedding_dimensions)
    else:
        raise ValueError("DOCUMENT_VECTOR_BACKEND must be 'local', 'sqlite', or 'zilliz'")
    retrieval = DocumentRetrievalService(embeddings, store)
    return DiagnosisProcessor(backend, retrieval, create_diagnosis_model(), DiagnosisSettings())
