from __future__ import annotations

from collections.abc import Sequence

from .embeddings import EmbeddingProvider
from .models import RetrievedPassage


class DocumentRetrievalService:
    """Tenant- and machine-filtered retrieval for internal AI-agent use."""
    def __init__(self, embeddings: EmbeddingProvider, store):
        if embeddings.dimensions != store.dimensions:
            raise ValueError("embedding provider dimensions do not match vector collection")
        self.embeddings = embeddings
        self.store = store

    def retrieve(self, organization_id: int, machine_id: int, query: str, limit: int = 5,
                 document_types: Sequence[str] | None = None) -> list[RetrievedPassage]:
        if organization_id <= 0 or machine_id <= 0:
            raise ValueError("organization_id and machine_id must be positive")
        if not query.strip():
            raise ValueError("query must not be blank")
        if not 1 <= limit <= 50:
            raise ValueError("limit must be between 1 and 50")
        vector = self.embeddings.embed([query])[0]
        return self.store.search(vector, organization_id, machine_id, limit, document_types)
