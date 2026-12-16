from __future__ import annotations

import hashlib
import json
import logging
from typing import Any, Literal, NotRequired, TypedDict

from pydantic import ValidationError

from documents.models import RetrievedPassage
from documents.retrieval import DocumentRetrievalService

from .config import DiagnosisSettings
from .llm import StructuredDiagnosisModel
from .models import (DiagnosisDraft, DiagnosisResult, EvidenceRecord, IncidentContext,
                     PossibleCause, SourceReference)
from .prompts import SYSTEM_PROMPT, diagnosis_prompt

logger = logging.getLogger("factoryops.diagnosis.agent")
_VALIDATION_RETRYABLE = {"A possible cause cited an evidence ID absent from the evidence catalog.",
                         "Each possible cause must cite at least one evidence item."}

READING_FIELDS = {
    "TEMPERATURE": "temperature",
    "VIBRATION": "vibration",
    "OPERATING_HOURS": "operating_hours",
    "OPERATING_HOUR": "operating_hours",
    "NOISE_LEVEL": "noise_level",
}


class DiagnosisState(TypedDict, total=False):
    context: IncidentContext
    evidence_catalog: dict[str, EvidenceRecord]
    abnormal_readings: list[str]
    missing_information: list[str]
    retrieved_context: list[EvidenceRecord]
    retrieval_query: str
    retrieval_attempt: int
    retry_count: int
    diagnosis_attempt: int
    draft: DiagnosisDraft | None
    validation_errors: list[str]
    final_diagnosis: DiagnosisResult
    correlation_id: NotRequired[str]


def analyze_incident(state: DiagnosisState) -> dict[str, Any]:
    context = state["context"]
    catalog: dict[str, EvidenceRecord] = {}
    abnormalities: list[str] = []
    missing: list[str] = []
    available_readings = context.readings.model_dump(exclude_none=True)

    for field, value in available_readings.items():
        evidence_id = f"sensor:{field}"
        matching = [limit for limit in context.machine.operating_limits
                    if READING_FIELDS.get(limit.parameter_key.strip().upper().replace("-", "_")) == field]
        unit = matching[0].unit if matching else None
        unit_text = f" {unit}" if unit else ""
        catalog[evidence_id] = EvidenceRecord(
            evidence_id=evidence_id, kind="SENSOR",
            text=f"Measured {field.replace('_', ' ')}: {value}{unit_text}.",
        )
        if not matching:
            missing.append(f"No configured operating limit was supplied for {field.replace('_', ' ')}.")
            continue

        limit = matching[0]
        lower = limit.minimum_value
        upper = limit.maximum_value
        range_text = "configured limit has no minimum or maximum" if lower is None and upper is None else \
            f"configured range is {lower if lower is not None else 'unbounded'} to {upper if upper is not None else 'unbounded'}{unit_text}"
        limit_id = f"limit:{field}"
        catalog[limit_id] = EvidenceRecord(
            evidence_id=limit_id, kind="OPERATING_LIMIT",
            text=f"Configured {field.replace('_', ' ')} {range_text}.",
        )
        if lower is not None and value < lower:
            abnormalities.append(f"{field.replace('_', ' ')} is below its configured minimum ({value} < {lower}{unit_text}).")
        elif upper is not None and value > upper:
            abnormalities.append(f"{field.replace('_', ' ')} is above its configured maximum ({value} > {upper}{unit_text}).")
        elif lower is not None or upper is not None:
            catalog[f"reading-in-range:{field}"] = EvidenceRecord(
                evidence_id=f"reading-in-range:{field}", kind="OPERATING_LIMIT",
                text=f"Measured {field.replace('_', ' ')} {value}{unit_text} is within the configured operating limit.",
            )

    if not available_readings:
        missing.append("No sensor readings were supplied.")
    if not context.title and not context.description and not context.symptoms:
        missing.append("No incident title or symptom description was supplied.")
    if not any((context.machine.machine_type, context.machine.manufacturer, context.machine.model_number)):
        missing.append("Machine type, manufacturer, and model specifications were not supplied.")

    for index, record in enumerate(context.maintenance_records[:10]):
        evidence_id = f"maintenance:{record.record_id}:{index}"
        detail = record.description
        if record.outcome:
            detail += f" Previous outcome: {record.outcome}"
        catalog[evidence_id] = EvidenceRecord(
            evidence_id=evidence_id, kind="MAINTENANCE", text=detail,
        )

    query_parts = [context.title, context.description, context.symptoms, context.machine.machine_type,
                   context.machine.manufacturer, context.machine.model_number,
                   context.machine.code, *abnormalities]
    query = " ".join(part.strip() for part in query_parts if part and part.strip())
    return {
        "evidence_catalog": catalog,
        "abnormal_readings": abnormalities,
        "missing_information": list(dict.fromkeys(missing)),
        "retrieval_query": query,
        "retrieval_attempt": 0,
        "retry_count": 0,
        "diagnosis_attempt": 0,
        "validation_errors": [],
    }


def retrieve_context(state: DiagnosisState, retrieval: DocumentRetrievalService,
                     settings: DiagnosisSettings) -> dict[str, Any]:
    context = state["context"]
    attempt = state.get("retrieval_attempt", 0) + 1
    query = state.get("retrieval_query", "")
    if attempt > 1:
        machine_terms = " ".join(part for part in (context.machine.machine_type,
                                                   context.machine.manufacturer,
                                                   context.machine.model_number,
                                                   context.machine.code) if part)
        query = f"{query} {machine_terms} troubleshooting procedure fault symptoms"
    passages = retrieval.retrieve(context.organization_id, context.machine_id, query,
                                  limit=settings.retrieval_limit)
    relevant = [passage for passage in passages if passage.similarity >= settings.min_similarity]
    no_relevant_evidence = not relevant
    if passages and not relevant:
        # Local hashed embeddings score lower than transformer embeddings. Keep the
        # best scoped passage available instead of silently hiding all document evidence.
        relevant = passages[:1]
    evidence: list[EvidenceRecord] = []
    remaining = settings.max_context_chars
    for index, passage in enumerate(relevant):
        if remaining <= 0:
            break
        bounded_text = passage.text[:min(2500, remaining)]
        if not bounded_text.strip():
            continue
        evidence_id = _manual_evidence_id(index, passage)
        evidence.append(EvidenceRecord(
            evidence_id=evidence_id, kind="MANUAL", text=bounded_text,
            document_id=passage.document_id, document_name=passage.document_name,
            page_start=passage.page_start, page_end=passage.page_end, score=passage.similarity,
        ))
        remaining -= len(bounded_text)

    catalog = dict(state.get("evidence_catalog", {}))
    catalog.update({item.evidence_id: item for item in evidence})
    return {
        "evidence_catalog": catalog,
        "retrieved_context": evidence,
        "retrieval_attempt": attempt,
        "retry_count": state.get("retry_count", 0) + (1 if attempt == 1 and no_relevant_evidence else 0),
    }


def diagnose_fault(state: DiagnosisState, model: StructuredDiagnosisModel) -> dict[str, Any]:
    context = state["context"]
    catalog = state.get("evidence_catalog", {})
    attempt = state.get("diagnosis_attempt", 0) + 1
    context_json = json.dumps(_bounded_incident_context(context), ensure_ascii=False)
    evidence_json = json.dumps([item.model_dump(mode="json") for item in catalog.values()], ensure_ascii=False)
    prompt = diagnosis_prompt(context_json, evidence_json, state.get("validation_errors", []))
    try:
        draft = model.invoke(SYSTEM_PROMPT, prompt)
        if not isinstance(draft, DiagnosisDraft):
            draft = DiagnosisDraft.model_validate(draft)
    except ValidationError as exc:
        logger.warning("Diagnosis model returned an invalid structured response incidentId=%s errors=%s",
                       context.incident_id, exc.errors(include_url=False))
        return {"draft": None, "diagnosis_attempt": attempt,
                "validation_errors": ["The model response did not match the diagnosis schema: "
                                      + "; ".join(error["msg"] for error in exc.errors(include_url=False))[:1200]]}
    return {"draft": draft, "diagnosis_attempt": attempt, "validation_errors": []}


def validate_diagnosis(state: DiagnosisState) -> dict[str, Any]:
    draft = state.get("draft")
    if draft is None:
        errors = state.get("validation_errors") or ["No structured diagnosis was returned."]
        return {"validation_errors": errors}

    catalog = state.get("evidence_catalog", {})
    errors: list[str] = []
    for cause in draft.possible_causes:
        if not cause.supporting_evidence_ids:
            errors.append("Each possible cause must cite at least one evidence item.")
            continue
        if any(evidence_id not in catalog for evidence_id in cause.supporting_evidence_ids):
            errors.append("A possible cause cited an evidence ID absent from the evidence catalog.")
    errors = list(dict.fromkeys(errors))
    if errors:
        logger.warning("Diagnosis evidence validation failed incidentId=%s errors=%s",
                       state["context"].incident_id, errors)
    return {"validation_errors": errors}


def finalize_diagnosis(state: DiagnosisState) -> dict[str, Any]:
    context = state["context"]
    draft = state.get("draft")
    errors = state.get("validation_errors", [])
    valid = draft is not None and not errors
    catalog = state.get("evidence_catalog", {})
    causes: list[PossibleCause] = []
    all_evidence: dict[str, EvidenceRecord] = {}
    if valid and draft is not None:
        for item in draft.possible_causes:
            cited = [catalog[evidence_id] for evidence_id in item.supporting_evidence_ids]
            all_evidence.update({evidence.evidence_id: evidence for evidence in cited})
            causes.append(PossibleCause(
                cause=item.cause, confidence=item.confidence, explanation=item.explanation,
                supporting_evidence=[evidence.text for evidence in cited],
                contradicting_or_missing_evidence=item.contradicting_or_missing_evidence,
                sources=[_source_reference(evidence) for evidence in cited],
            ))

    sources = [_source_reference(evidence) for evidence in all_evidence.values()
               if evidence.kind in {"MANUAL", "MAINTENANCE"}]
    support = list(dict.fromkeys(text for cause in causes for text in cause.supporting_evidence))
    if valid and draft is not None:
        status = draft.status
        summary = draft.summary
        checks = draft.recommended_checks
        actions = draft.recommended_actions
    else:
        status = "INSUFFICIENT_EVIDENCE"
        summary = "No validated, evidence-grounded diagnosis could be produced. A qualified human must review the incident and gather more information."
        checks, actions = [], []
        causes, sources, support = [], [], []

    result = DiagnosisResult(
        incident_id=context.incident_id,
        idempotency_key=diagnosis_idempotency_key(context.incident_id),
        status=status, severity=context.severity, summary=summary, possible_causes=causes,
        supporting_evidence=support, recommended_checks=checks, recommended_actions=actions,
        references=sources, missing_information=state.get("missing_information", []),
        requires_human_approval=True,
    )
    logger.info("Diagnosis graph completed incidentId=%s status=%s causes=%s correlationId=%s",
                context.incident_id, result.status, len(result.possible_causes),
                state.get("correlation_id", ""))
    return {"final_diagnosis": result}


def diagnosis_idempotency_key(incident_id: int) -> str:
    if incident_id <= 0:
        raise ValueError("incident_id must be positive")
    return f"diagnosis:incident:{incident_id}:v1"


def build_diagnosis_graph(retrieval: DocumentRetrievalService, model: StructuredDiagnosisModel,
                          settings: DiagnosisSettings | None = None):
    try:
        from langgraph.graph import END, START, StateGraph
    except ModuleNotFoundError as exc:
        raise RuntimeError("Install LangGraph from python_agents/requirements.txt") from exc
    settings = settings or DiagnosisSettings()

    builder = StateGraph(DiagnosisState)
    builder.add_node("analyze_incident", analyze_incident)
    builder.add_node("retrieve_context", lambda state: retrieve_context(state, retrieval, settings))
    builder.add_node("diagnose_fault", lambda state: diagnose_fault(state, model))
    builder.add_node("validate_diagnosis", validate_diagnosis)
    builder.add_node("finalize_diagnosis", finalize_diagnosis)
    builder.add_edge(START, "analyze_incident")
    builder.add_edge("analyze_incident", "retrieve_context")
    builder.add_conditional_edges("retrieve_context", _after_retrieval,
                                  {"retry_retrieval": "retrieve_context", "diagnose": "diagnose_fault"})
    builder.add_edge("diagnose_fault", "validate_diagnosis")
    builder.add_conditional_edges("validate_diagnosis", _after_validation,
                                  {"retry_diagnosis": "diagnose_fault", "finalize": "finalize_diagnosis"})
    builder.add_edge("finalize_diagnosis", END)
    return builder.compile()


def _after_retrieval(state: DiagnosisState) -> Literal["retry_retrieval", "diagnose"]:
    if state.get("retrieval_attempt", 0) == 1 and state.get("retry_count", 0) > 0:
        return "retry_retrieval"
    return "diagnose"


def _after_validation(state: DiagnosisState) -> Literal["retry_diagnosis", "finalize"]:
    errors = state.get("validation_errors", [])
    retryable = any(error.startswith(tuple(_VALIDATION_RETRYABLE)) for error in errors)
    if retryable and state.get("diagnosis_attempt", 0) < 2:
        return "retry_diagnosis"
    return "finalize"


def _manual_evidence_id(index: int, passage: RetrievedPassage) -> str:
    identity = f"{index}:{passage.document_id}:{passage.page_start}:{passage.page_end}"
    digest = hashlib.sha256(identity.encode("utf-8")).hexdigest()[:12]
    return f"manual:{digest}"


def _source_reference(evidence: EvidenceRecord) -> SourceReference:
    if evidence.kind == "MANUAL":
        page = f"pages {evidence.page_start}-{evidence.page_end}" if evidence.page_end != evidence.page_start else f"page {evidence.page_start}"
        return SourceReference(evidence_id=evidence.evidence_id, source_type=evidence.kind,
                               title=evidence.document_name or "Retrieved manual", source=page,
                               document_id=evidence.document_id, page_start=evidence.page_start,
                               page_end=evidence.page_end)
    if evidence.kind == "MAINTENANCE":
        return SourceReference(evidence_id=evidence.evidence_id, source_type=evidence.kind,
                               title="Historical maintenance record", source=evidence.evidence_id)
    return SourceReference(evidence_id=evidence.evidence_id, source_type=evidence.kind,
                           title=evidence.kind.replace("_", " ").title(), source=evidence.text)


def _bounded_incident_context(context: IncidentContext) -> dict[str, Any]:
    return {
        "incidentId": context.incident_id,
        "organizationId": context.organization_id,
        "machineId": context.machine_id,
        "title": context.title[:180],
        "description": context.description[:2000],
        "symptoms": (context.symptoms or "")[:2000],
        "severity": context.severity,
        "detectedAt": context.detected_at.isoformat(),
        "sensorReadings": context.readings.model_dump(exclude_none=True),
        "machine": {
            "name": context.machine.name,
            "code": context.machine.code,
            "type": context.machine.machine_type,
            "manufacturer": context.machine.manufacturer,
            "model": context.machine.model_number,
            "operatingLimits": [item.model_dump() for item in context.machine.operating_limits[:30]],
        },
        "historicalMaintenance": [item.model_dump(mode="json") for item in context.maintenance_records[:10]],
    }
