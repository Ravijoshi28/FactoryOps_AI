from __future__ import annotations

import hashlib
from collections.abc import Iterable, Sequence
from typing import Any

from .models import DocumentChunk, RetrievedPassage


class ZillizVectorStore:
    def __init__(self, uri: str, token: str, collection: str, dimensions: int, client: Any | None = None):
        if not uri or not token or token == ":":
            raise ValueError("ZILLIZ_URI and a Zilliz token or username/password are required")
        if dimensions <= 0:
            raise ValueError("embedding dimensions must be positive")
        try:
            from pymilvus import DataType, MilvusClient
        except ModuleNotFoundError as exc:
            raise RuntimeError("Install Zilliz dependencies with: pip install -r requirements.txt") from exc
        self._data_type = DataType
        self.client = client if client is not None else MilvusClient(uri=uri, token=token)
        self.collection = collection
        self.dimensions = dimensions
        self._ensure_collection()

    def _ensure_collection(self) -> None:
        if self.client.has_collection(self.collection):
            description = self.client.describe_collection(collection_name=self.collection)
            fields = description.get("fields") or description.get("schema", {}).get("fields", [])
            field_names = {field.get("name", field.get("field_name", field.get("fieldName")))
                           for field in fields}
            required = {"chunk_id", "document_id", "organization_id", "machine_id", "document_type",
                        "document_name", "page_start", "page_end", "chunk_index", "chunk_text",
                        "metadata", "created_at", "embedding"}
            missing = required - field_names
            if missing:
                raise ValueError(f"existing Zilliz collection is missing fields: {', '.join(sorted(missing))}")
            vector = next((field for field in fields
                           if field.get("name", field.get("field_name", field.get("fieldName"))) == "embedding"), None)
            params = vector.get("params", vector.get("type_params", {}))
            dimension = params.get("dim", vector.get("dim"))
            if dimension is None:
                raise ValueError("existing Zilliz collection embedding field has no declared dimension")
            if int(dimension) != self.dimensions:
                raise ValueError(f"existing Zilliz collection dimension {dimension} does not match configured dimension {self.dimensions}")
            self.client.load_collection(collection_name=self.collection)
            return
        schema = self.client.create_schema(auto_id=False, enable_dynamic_field=False)
        schema.add_field("chunk_id", self._data_type.VARCHAR, max_length=64, is_primary=True)
        schema.add_field("document_id", self._data_type.VARCHAR, max_length=256)
        schema.add_field("organization_id", self._data_type.INT64)
        schema.add_field("machine_id", self._data_type.INT64)
        schema.add_field("document_type", self._data_type.VARCHAR, max_length=128)
        schema.add_field("document_name", self._data_type.VARCHAR, max_length=512)
        schema.add_field("page_start", self._data_type.INT64)
        schema.add_field("page_end", self._data_type.INT64)
        schema.add_field("chunk_index", self._data_type.INT64)
        schema.add_field("chunk_text", self._data_type.VARCHAR, max_length=65535)
        schema.add_field("metadata", self._data_type.JSON)
        schema.add_field("created_at", self._data_type.INT64)
        schema.add_field("embedding", self._data_type.FLOAT_VECTOR, dim=self.dimensions)
        indexes = self.client.prepare_index_params()
        indexes.add_index(field_name="embedding", index_type="AUTOINDEX", metric_type="COSINE")
        for field in ("organization_id", "machine_id", "document_id", "document_type"):
            indexes.add_index(field_name=field, index_type="INVERTED")
        self.client.create_collection(collection_name=self.collection, schema=schema, index_params=indexes)
        self.client.load_collection(collection_name=self.collection)

    def replace_document(self, document_id: str, organization_id: int,
                         rows: Iterable[dict[str, Any]]) -> None:
        expression = f'document_id == "{self._escape(document_id)}" and organization_id == {organization_id}'
        self.client.delete(collection_name=self.collection, filter=expression)
        batch: list[dict[str, Any]] = []
        for row in rows:
            batch.append(row)
            if len(batch) >= 128:
                self.client.insert(collection_name=self.collection, data=batch)
                batch = []
        if batch:
            self.client.insert(collection_name=self.collection, data=batch)

    def delete_document(self, document_id: str, organization_id: int) -> None:
        expression = f'document_id == "{self._escape(document_id)}" and organization_id == {organization_id}'
        self.client.delete(collection_name=self.collection, filter=expression)

    def search(self, vector: list[float], organization_id: int, machine_id: int,
               limit: int, document_types: Sequence[str] | None = None) -> list[RetrievedPassage]:
        if len(vector) != self.dimensions:
            raise ValueError(f"query vector has {len(vector)} dimensions; expected {self.dimensions}")
        if organization_id <= 0 or machine_id <= 0 or limit <= 0:
            raise ValueError("organization_id, machine_id, and limit must be positive")
        filters = [f"organization_id == {organization_id}", f"(machine_id == {machine_id} or machine_id == 0)"]
        if document_types:
            values = ", ".join(f'"{self._escape(value)}"' for value in document_types)
            filters.append(f"document_type in [{values}]")
        response = self.client.search(
            collection_name=self.collection,
            data=[vector],
            anns_field="embedding",
            filter=" and ".join(filters),
            limit=limit,
            output_fields=["document_id", "organization_id", "machine_id", "document_type",
                           "document_name", "page_start", "page_end", "chunk_text", "metadata"],
            search_params={"metric_type": "COSINE", "params": {}},
        )
        hits = response[0] if response else []
        passages = []
        for hit in hits:
            entity = hit.get("entity", hit)
            stored_machine = entity.get("machine_id", 0)
            passages.append(RetrievedPassage(
                text=entity["chunk_text"], document_id=entity["document_id"],
                document_name=entity.get("document_name", ""),
                machine_id=stored_machine or None, page_start=entity["page_start"],
                page_end=entity["page_end"], similarity=float(hit.get("distance", hit.get("score", 0.0))),
                document_type=entity["document_type"], metadata=entity.get("metadata") or {},
            ))
        return passages

    @staticmethod
    def _escape(value: str) -> str:
        return value.replace("\\", "\\\\").replace('"', '\\"')


def chunk_rows(chunks: Sequence[DocumentChunk], embeddings: Sequence[Sequence[float]]) -> list[dict[str, Any]]:
    if len(chunks) != len(embeddings):
        raise ValueError("each chunk must have exactly one embedding")
    rows = []
    for chunk, vector in zip(chunks, embeddings, strict=True):
        identifier = f"{chunk.organization_id}:{chunk.document_id}:{chunk.chunk_index}"
        chunk_id = hashlib.sha256(identifier.encode("utf-8")).hexdigest()
        rows.append({
            "chunk_id": chunk_id,
            "document_id": chunk.document_id,
            "organization_id": chunk.organization_id,
            "machine_id": chunk.machine_id or 0,
            "document_type": chunk.document_type,
            "document_name": chunk.document_name,
            "page_start": chunk.page_start,
            "page_end": chunk.page_end,
            "chunk_index": chunk.chunk_index,
            "chunk_text": chunk.text,
            "metadata": chunk.metadata,
            "created_at": int(chunk.created_at.timestamp() * 1000),
            "embedding": list(vector),
        })
    return rows
