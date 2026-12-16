from __future__ import annotations

from datetime import datetime
from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator


Severity = Literal["LOW", "MEDIUM", "HIGH", "CRITICAL"]
DiagnosisStatus = Literal["REQUIRES_INSPECTION", "INSUFFICIENT_EVIDENCE"]
EvidenceKind = Literal["SENSOR", "OPERATING_LIMIT", "MANUAL", "MAINTENANCE"]

def _to_camel(value: str) -> str:
    first, *rest = value.split("_")
    return first + "".join(part.capitalize() for part in rest)



class ContractModel(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True,
                              alias_generator=lambda value: _to_camel(value),
                              validate_by_name=True, validate_by_alias=True)


class SensorReadings(ContractModel):
    temperature: float | None = None
    vibration: float | None = None
    operating_hours: float | None = None
    noise_level: float | None = None


class OperatingLimit(ContractModel):
    parameter_key: str = Field(min_length=1, max_length=80)
    minimum_value: float | None = None
    maximum_value: float | None = None
    unit: str | None = Field(default=None, max_length=24)

    @model_validator(mode="after")
    def check_range(self):
        if (self.minimum_value is not None and self.maximum_value is not None
                and self.minimum_value > self.maximum_value):
            raise ValueError("minimum operating limit cannot exceed maximum")
        return self


class MachineContext(ContractModel):
    id: int = Field(gt=0)
    organization_id: int = Field(gt=0)
    name: str = Field(default="", max_length=150)
    code: str = Field(default="", max_length=80)
    machine_type: str = Field(default="", max_length=100)
    manufacturer: str | None = Field(default=None, max_length=120)
    model_number: str | None = Field(default=None, max_length=120)
    operating_limits: list[OperatingLimit] = Field(default_factory=list, max_length=100)


class MaintenanceContext(ContractModel):
    record_id: int | str
    performed_at: datetime | None = None
    maintenance_type: str = Field(default="", max_length=80)
    description: str = Field(min_length=1, max_length=2000)
    outcome: str | None = Field(default=None, max_length=1000)


class IncidentContext(ContractModel):
    incident_id: int = Field(gt=0)
    organization_id: int = Field(gt=0)
    machine_id: int = Field(gt=0)
    title: str = Field(default="", max_length=180)
    description: str = Field(default="", max_length=2000)
    symptoms: str | None = Field(default=None, max_length=2000)
    severity: Severity
    detected_at: datetime
    readings: SensorReadings = Field(default_factory=SensorReadings)
    machine: MachineContext
    maintenance_records: list[MaintenanceContext] = Field(default_factory=list, max_length=100)

    @model_validator(mode="after")
    def check_tenant_scope(self):
        if self.machine.id != self.machine_id:
            raise ValueError("machine context id does not match incident machine_id")
        if self.machine.organization_id != self.organization_id:
            raise ValueError("machine organization does not match incident organization")
        return self


class EvidenceRecord(ContractModel):
    evidence_id: str
    kind: EvidenceKind
    text: str = Field(min_length=1, max_length=4000)
    document_id: str | None = None
    document_name: str | None = None
    page_start: int | None = Field(default=None, ge=1)
    page_end: int | None = Field(default=None, ge=1)
    score: float | None = None


class CauseDraft(ContractModel):
    cause: str = Field(min_length=3, max_length=240)
    confidence: float = Field(ge=0.0, le=1.0)
    explanation: str = Field(min_length=3, max_length=1500)
    supporting_evidence_ids: list[str] = Field(min_length=1, max_length=8)
    contradicting_or_missing_evidence: list[str] = Field(default_factory=list, max_length=8)


class DiagnosisDraft(ContractModel):
    status: DiagnosisStatus
    summary: str = Field(min_length=3, max_length=1500)
    possible_causes: list[CauseDraft] = Field(default_factory=list, max_length=5)
    recommended_checks: list[str] = Field(default_factory=list, max_length=10)
    recommended_actions: list[str] = Field(default_factory=list, max_length=10)

    @model_validator(mode="after")
    def check_status_causes(self):
        if self.status == "REQUIRES_INSPECTION" and not self.possible_causes:
            raise ValueError("REQUIRES_INSPECTION requires at least one possible cause")
        if self.status == "INSUFFICIENT_EVIDENCE" and self.possible_causes:
            raise ValueError("INSUFFICIENT_EVIDENCE cannot contain asserted possible causes")
        return self


class SourceReference(ContractModel):
    evidence_id: str
    source_type: EvidenceKind
    title: str
    source: str
    document_id: str | None = None
    page_start: int | None = None
    page_end: int | None = None


class PossibleCause(ContractModel):
    cause: str
    confidence: float = Field(ge=0.0, le=1.0)
    explanation: str
    supporting_evidence: list[str]
    contradicting_or_missing_evidence: list[str]
    sources: list[SourceReference]


class DiagnosisResult(ContractModel):
    incident_id: int
    idempotency_key: str
    status: DiagnosisStatus
    severity: Severity
    summary: str
    possible_causes: list[PossibleCause]
    supporting_evidence: list[str]
    recommended_checks: list[str]
    recommended_actions: list[str]
    references: list[SourceReference]
    missing_information: list[str]
    requires_human_approval: Literal[True] = True

    def to_api_dict(self) -> dict[str, Any]:
        """Serialize with camelCase aliases for a future backend diagnosis contract."""
        data = self.model_dump(mode="json")
        return _camelize(data)


def _camelize(value: Any) -> Any:
    if isinstance(value, list):
        return [_camelize(item) for item in value]
    if isinstance(value, dict):
        return {_to_camel(key): _camelize(item) for key, item in value.items()}
    return value
