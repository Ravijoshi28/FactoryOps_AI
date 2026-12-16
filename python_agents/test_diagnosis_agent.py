from __future__ import annotations

import json
import unittest
from unittest.mock import AsyncMock, Mock
from datetime import datetime, timezone
from pathlib import Path

import httpx
from documents.models import RetrievedPassage
from diagnosis.agent import build_diagnosis_graph, diagnosis_idempotency_key
from diagnosis.backend import ContextResponse, DiagnosisBackendClient, DiagnosisProcessor, PermanentBackendError
from diagnosis.config import DiagnosisSettings
from diagnosis.models import (CauseDraft, DiagnosisDraft, IncidentContext, MachineContext,
                              OperatingLimit, SensorReadings)
from incident_consumer import Settings, handle_message


FIXTURE = Path(__file__).parent / "tests" / "fixtures" / "pump_manual.txt"


def incident(**changes):
    data = {
        "incident_id": 1001, "organization_id": 10, "machine_id": 20,
        "title": "Pump vibration and seal leakage", "description": "Vibration is elevated and seal is leaking.",
        "severity": "HIGH", "detected_at": datetime.now(timezone.utc),
        "readings": {"vibration": 8.2, "operating_hours": 1100},
        "machine": {"id": 20, "organization_id": 10, "name": "Pump 100", "code": "P-100",
                    "machine_type": "pump", "manufacturer": "FactoryCo", "model_number": "100",
                    "operating_limits": [{"parameter_key": "VIBRATION", "maximum_value": 5.0, "unit": "mm/s"}]},
        "maintenance_records": [],
    }
    data.update(changes)
    return IncidentContext.model_validate(data)


class FakeRetrieval:
    def __init__(self, texts=None, organizations=None):
        self.texts = texts if texts is not None else [FIXTURE.read_text(encoding="utf-8")]
        self.organizations = organizations if organizations is not None else []
        self.calls = []

    def retrieve(self, organization_id, machine_id, query, limit=5, document_types=None):
        self.calls.append((organization_id, machine_id, query))
        self.organizations.append(organization_id)
        return [RetrievedPassage(text=text, document_id="manual-100", document_name="Pump 100 Service Manual",
                                 machine_id=machine_id, page_start=1, page_end=1, similarity=0.9,
                                 document_type="MACHINE_MANUAL", metadata={}) for text in self.texts]


class FakeModel:
    def __init__(self, transform=None):
        self.transform = transform
        self.calls = 0
        self.seen_evidence = []

    def invoke(self, system_prompt, user_prompt):
        self.calls += 1
        payload = json.loads(user_prompt.split("EVIDENCE_CATALOG_JSON:\n", 1)[1])
        self.seen_evidence.append(payload)
        available = {item["evidence_id"]: item["text"] for item in payload}
        candidates = [key for key in available if key.startswith("manual:")]
        if not candidates:
            candidates = [key for key in available if key.startswith("limit:")]
        if not candidates:
            result = DiagnosisDraft(status="INSUFFICIENT_EVIDENCE",
                                    summary="More sensor and manual evidence is needed.")
            return self.transform(result, self.calls) if self.transform else result
        result = DiagnosisDraft(status="REQUIRES_INSPECTION", summary="Inspect the pump with a qualified technician.",
                                possible_causes=[CauseDraft(cause="Bearing degradation", confidence=0.65,
                                    explanation="Elevated vibration can be consistent with bearing wear.",
                                    supporting_evidence_ids=[candidates[0]],
                                    contradicting_or_missing_evidence=["No direct bearing inspection is available."])] ,
                                recommended_checks=["Inspect the drive bearings."],
                                recommended_actions=["Arrange a qualified technician inspection."])
        return self.transform(result, self.calls) if self.transform else result


class DiagnosisAgentTests(unittest.TestCase):
    def graph(self, retrieval=None, model=None, threshold=0.2):
        return build_diagnosis_graph(retrieval or FakeRetrieval(), model or FakeModel(),
                                     DiagnosisSettings(min_similarity=threshold, max_context_chars=10000))

    def test_end_to_end_with_sample_manual_and_human_approval(self):
        retrieval = FakeRetrieval()
        result = self.graph(retrieval=retrieval).invoke({"context": incident()})["final_diagnosis"]
        self.assertEqual(result.status, "REQUIRES_INSPECTION")
        self.assertTrue(result.requires_human_approval)
        self.assertIn("maximum inlet pressure is 8 bar", result.possible_causes[0].supporting_evidence[0].lower())
        self.assertEqual(result.references[0].document_id, "manual-100")
        self.assertEqual(retrieval.calls[0][:2], (10, 20))

    def test_multiple_possible_causes_are_preserved(self):
        model = FakeModel()
        def add_cause(draft, _):
            draft.possible_causes.append(draft.possible_causes[0].model_copy(update={"cause": "Seal damage"}))
            return draft
        result = self.graph(model=FakeModel(add_cause)).invoke({"context": incident()})["final_diagnosis"]
        self.assertEqual(len(result.possible_causes), 2)

    def test_missing_readings_reported_without_fabricating_limits(self):
        ctx = incident(readings=SensorReadings(), machine=MachineContext(id=20, organization_id=10))
        state = self.graph(retrieval=FakeRetrieval(texts=[]), model=FakeModel()).invoke({"context": ctx})
        self.assertIn("No sensor readings were supplied.", state["final_diagnosis"].missing_information)
        self.assertEqual(state["final_diagnosis"].status, "INSUFFICIENT_EVIDENCE")

    def test_out_of_range_value_uses_only_the_configured_limit(self):
        model = FakeModel()
        self.graph(model=model).invoke({"context": incident()})
        evidence = json.dumps(model.seen_evidence[0])
        self.assertIn("8.2", evidence)
        self.assertIn("5.0", evidence)
        self.assertIn("Configured vibration", evidence)

    def test_empty_and_irrelevant_retrieval_trigger_one_broader_retry(self):
        retrieval = FakeRetrieval(texts=[])
        self.graph(retrieval=retrieval).invoke({"context": incident()})
        self.assertEqual(len(retrieval.calls), 2)
        irrelevant = FakeRetrieval()
        model = FakeModel()
        result = self.graph(retrieval=irrelevant, model=model, threshold=0.95).invoke({"context": incident()})["final_diagnosis"]
        self.assertEqual(result.status, "REQUIRES_INSPECTION")
        self.assertTrue(any(item["kind"] == "MANUAL" for item in model.seen_evidence[0]))
        self.assertEqual(len(irrelevant.calls), 2)
        self.assertIn("troubleshooting procedure fault symptoms", irrelevant.calls[1][2])

    def test_low_scoring_local_manual_is_still_passed_as_evidence(self):
        class LowScoreRetrieval(FakeRetrieval):
            def retrieve(self, organization_id, machine_id, query, limit=5, document_types=None):
                self.calls.append((organization_id, machine_id, query))
                return [RetrievedPassage(text="Inspect pump bearing wear and vibration.",
                    document_id="manual-local", document_name="Pump manual", machine_id=machine_id,
                    page_start=1, page_end=1, similarity=0.08, document_type="MANUAL", metadata={})]
        retrieval = LowScoreRetrieval()
        model = FakeModel()
        result = self.graph(retrieval=retrieval, model=model, threshold=0.2).invoke(
            {"context": incident()})["final_diagnosis"]
        self.assertEqual(result.status, "REQUIRES_INSPECTION")
        self.assertTrue(any(item["kind"] == "MANUAL" for item in model.seen_evidence[0]))

    def test_schema_validation_failure_is_not_swallowed_or_retried_as_citation_issue(self):
        class InvalidModel:
            calls = 0
            def invoke(self, *_):
                self.calls += 1
                raise __import__("pydantic").ValidationError.from_exception_data(
                    "DiagnosisDraft", [{"type": "missing", "loc": ("summary",), "input": {}}])
        model = InvalidModel()
        result = self.graph(model=model).invoke({"context": incident()})["final_diagnosis"]
        self.assertEqual(model.calls, 1)
        self.assertEqual(result.status, "INSUFFICIENT_EVIDENCE")

    def test_conflicting_manual_evidence_is_kept_for_model(self):
        retrieval = FakeRetrieval(texts=["Manual A: replace bearing at 500 hours.", "Manual B: bearing is sealed; do not lubricate."])
        model = FakeModel()
        result = self.graph(retrieval=retrieval, model=model).invoke({"context": incident()})["final_diagnosis"]
        evidence_text = " ".join(item["text"] for item in model.seen_evidence[0])
        self.assertIn("replace bearing", evidence_text)
        self.assertIn("do not lubricate", evidence_text)
        self.assertEqual(len(result.references), 1)

    def test_invalid_evidence_reference_retries_once_then_fails_closed(self):
        def invalid(draft, _):
            draft.possible_causes[0] = draft.possible_causes[0].model_copy(update={"supporting_evidence_ids": ["fake:id"]})
            return draft
        model = FakeModel(invalid)
        result = self.graph(model=model).invoke({"context": incident()})["final_diagnosis"]
        self.assertEqual(model.calls, 2)
        self.assertEqual(result.status, "INSUFFICIENT_EVIDENCE")
        self.assertEqual(result.possible_causes, [])

    def test_tenant_filter_arguments_and_stable_duplicate_key(self):
        retrieval = FakeRetrieval()
        self.graph(retrieval=retrieval).invoke({"context": incident(organization_id=11,
            machine=MachineContext(id=20, organization_id=11))})
        self.assertEqual(retrieval.calls[0][:2], (11, 20))
        self.assertEqual(diagnosis_idempotency_key(1001), diagnosis_idempotency_key(1001))
        with self.assertRaises(ValueError):
            diagnosis_idempotency_key(0)

    def test_provider_timeout_propagates_for_consumer_redelivery(self):
        class TimeoutModel:
            def invoke(self, *_):
                raise TimeoutError("provider timeout")
        with self.assertRaises(TimeoutError):
            self.graph(model=TimeoutModel()).invoke({"context": incident()})

    def test_worker_fetches_server_context_and_persists_before_success(self):
        class Backend:
            def __init__(self): self.saved = None
            def fetch_context(self, incident_id, correlation_id):
                self.fetched = (incident_id, correlation_id)
                return ContextResponse(incident(), False)
            def save_diagnosis(self, incident_id, result, correlation_id):
                self.saved = (incident_id, result, correlation_id)
        backend = Backend()
        processor = DiagnosisProcessor(backend, FakeRetrieval(), FakeModel(),
                                       DiagnosisSettings(max_context_chars=10000))
        processor.process({"incidentId": 1001, "organizationId": 10, "machineId": 20}, "corr-1001")
        self.assertEqual(backend.fetched, (1001, "corr-1001"))
        self.assertEqual(backend.saved[0], 1001)
        self.assertEqual(backend.saved[2], "corr-1001")

    def test_worker_rejects_event_tenant_mismatch(self):
        class Backend:
            def fetch_context(self, *_): return ContextResponse(incident(), False)
        processor = DiagnosisProcessor(Backend(), FakeRetrieval(), FakeModel(),
                                       DiagnosisSettings(max_context_chars=10000))
        with self.assertRaises(PermanentBackendError):
            processor.process({"incidentId": 1001, "organizationId": 99, "machineId": 20}, "corr")

    def test_backend_client_authenticates_and_parses_camel_case_context(self):
        context = incident()
        captured = {}
        def handler(request):
            captured["token"] = request.headers.get("X-Service-Token")
            body = context.model_dump(mode="json", by_alias=True)
            body["alreadyProcessed"] = True
            return httpx.Response(200, json=body)
        backend = DiagnosisBackendClient("http://backend.test", "test-secret")
        backend.client.close()
        backend.client = httpx.Client(base_url="http://backend.test", headers={"X-Service-Token": "test-secret"},
                                      transport=httpx.MockTransport(handler))
        fetched = backend.fetch_context(1001, "corr")
        self.assertEqual(captured["token"], "test-secret")
        self.assertTrue(fetched.already_processed)
        self.assertEqual(fetched.context.organization_id, 10)
        backend.close()


class DiagnosisConsumerIntegrationTests(unittest.IsolatedAsyncioTestCase):
    async def test_incident_event_runs_graph_persists_then_acks(self):
        sequence = []
        body = json.dumps({"schemaVersion": 1, "incidentId": 1001, "organizationId": 10,
            "machineId": 20, "severity": "HIGH", "detectedAt": "2026-12-12T00:00:00Z"}).encode()
        message = Mock(body=body, headers={}, message_id="1001", correlation_id="corr-1001", ack=AsyncMock())
        class Store:
            def contains(self, _): return False
            def add(self, _): sequence.append("inbox")
        class Backend:
            def fetch_context(self, *_):
                sequence.append("context")
                return ContextResponse(incident(), False)
            def save_diagnosis(self, *_):
                sequence.append("persisted")
                return {}
            def mark_failed(self, *_): pass
        processor = DiagnosisProcessor(Backend(), FakeRetrieval(), FakeModel(),
                                       DiagnosisSettings(max_context_chars=10000))
        async def ack(): sequence.append("ack")
        message.ack.side_effect = ack
        await handle_message(message, Mock(publish=AsyncMock()), Mock(publish=AsyncMock()),
                             Store(), Settings(), processor)
        self.assertEqual(sequence, ["context", "persisted", "inbox", "ack"])

    async def test_backend_failure_routes_retry_before_ack(self):
        sequence = []
        body = json.dumps({"schemaVersion": 1, "incidentId": 1001, "organizationId": 10,
            "machineId": 20, "severity": "HIGH", "detectedAt": "2026-12-12T00:00:00Z"}).encode()
        message = Mock(body=body, headers={}, message_id="1001", correlation_id="corr-1001", ack=AsyncMock())
        class Store:
            def contains(self, _): return False
            def add(self, _): sequence.append("inbox")
        class Processor:
            def process(self, *_): raise ConnectionError("temporary backend failure")
            def mark_failed(self, *_): pass
        async def publish(*_, **__): sequence.append("retry-published")
        async def ack(): sequence.append("ack")
        message.ack.side_effect = ack
        await handle_message(message, Mock(publish=AsyncMock(side_effect=publish)), Mock(publish=AsyncMock()),
                             Store(), Settings(), Processor())
        self.assertEqual(sequence, ["retry-published", "ack"])


if __name__ == "__main__":
    unittest.main()
