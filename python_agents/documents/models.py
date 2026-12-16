from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any


@dataclass(frozen=True)
class DocumentMetadata:
    document_id: str
    organization_id: int
    machine_id: int | None
    document_type: str
    document_name: str
    source_uri: str
    attributes: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self) -> None:
        if not self.document_id.strip():
            raise ValueError("document_id is required")
        if len(self.document_id.encode("utf-8")) > 256:
            raise ValueError("document_id exceeds the 256-byte storage limit")
        if self.organization_id <= 0:
            raise ValueError("organization_id must be positive")
        if self.machine_id is not None and self.machine_id <= 0:
            raise ValueError("machine_id must be positive or null")
        if not self.document_type.strip() or not self.document_name.strip():
            raise ValueError("document_type and document_name are required")
        if len(self.document_type.encode("utf-8")) > 128 or len(self.document_name.encode("utf-8")) > 512:
            raise ValueError("document_type or document_name exceeds the vector schema limit")
        if not isinstance(self.attributes, dict):
            raise ValueError("document attributes must be a JSON object")


@dataclass(frozen=True)
class ExtractedPage:
    page_number: int
    text: str


@dataclass(frozen=True)
class DocumentChunk:
    document_id: str
    organization_id: int
    machine_id: int | None
    document_type: str
    document_name: str
    chunk_index: int
    page_start: int
    page_end: int
    text: str
    metadata: dict[str, Any] = field(default_factory=dict)
    created_at: datetime = field(default_factory=lambda: datetime.now(timezone.utc))


@dataclass(frozen=True)
class RetrievedPassage:
    text: str
    document_id: str
    document_name: str
    machine_id: int | None
    page_start: int
    page_end: int
    similarity: float
    document_type: str
    metadata: dict[str, Any]
