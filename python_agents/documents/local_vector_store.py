"""SQLite-backed local passage store with tenant-filtered cosine retrieval."""
from __future__ import annotations

import json
import math
import sqlite3
from collections.abc import Iterable, Sequence
from pathlib import Path
from typing import Any

from .models import RetrievedPassage


class SQLiteVectorStore:
    """Persist embeddings locally; no hosted vector service or credentials required."""

    def __init__(self, filename: str | Path, dimensions: int):
        if dimensions <= 0:
            raise ValueError("embedding dimensions must be positive")
        self.filename = str(filename)
        self.dimensions = dimensions
        path = Path(self.filename)
        path.parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as connection:
            connection.execute("""CREATE TABLE IF NOT EXISTS document_chunks (
                chunk_id TEXT PRIMARY KEY,
                document_id TEXT NOT NULL,
                organization_id INTEGER NOT NULL,
                machine_id INTEGER NOT NULL,
                document_type TEXT NOT NULL,
                document_name TEXT NOT NULL,
                page_start INTEGER NOT NULL,
                page_end INTEGER NOT NULL,
                chunk_text TEXT NOT NULL,
                metadata TEXT NOT NULL,
                embedding TEXT NOT NULL
            )""")
            connection.execute("CREATE INDEX IF NOT EXISTS idx_chunks_scope "
                               "ON document_chunks(organization_id, machine_id, document_type)")
            connection.execute("CREATE INDEX IF NOT EXISTS idx_chunks_document "
                               "ON document_chunks(organization_id, document_id)")

    def _connect(self) -> sqlite3.Connection:
        connection = sqlite3.connect(self.filename, timeout=15)
        connection.row_factory = sqlite3.Row
        return connection

    def replace_document(self, document_id: str, organization_id: int,
                         rows: Iterable[dict[str, Any]]) -> None:
        with self._connect() as connection:
            connection.execute("DELETE FROM document_chunks WHERE document_id=? AND organization_id=?",
                               (document_id, organization_id))
            batch = []
            for row in rows:
                vector = row["embedding"]
                if len(vector) != self.dimensions:
                    raise ValueError("embedding vector has the wrong dimensions")
                batch.append((row["chunk_id"], row["document_id"], row["organization_id"],
                              row["machine_id"], row["document_type"], row["document_name"],
                              row["page_start"], row["page_end"], row["chunk_text"],
                              json.dumps(row.get("metadata") or {}, ensure_ascii=False),
                              json.dumps(vector, separators=(",", ":"))))
                if len(batch) >= 128:
                    self._insert(connection, batch)
                    batch.clear()
            if batch:
                self._insert(connection, batch)

    @staticmethod
    def _insert(connection: sqlite3.Connection, rows: list[tuple]) -> None:
        connection.executemany("""INSERT INTO document_chunks
            (chunk_id, document_id, organization_id, machine_id, document_type,
             document_name, page_start, page_end, chunk_text, metadata, embedding)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", rows)

    def delete_document(self, document_id: str, organization_id: int) -> None:
        with self._connect() as connection:
            connection.execute("DELETE FROM document_chunks WHERE document_id=? AND organization_id=?",
                               (document_id, organization_id))

    def search(self, vector: list[float], organization_id: int, machine_id: int,
               limit: int, document_types: Sequence[str] | None = None) -> list[RetrievedPassage]:
        if len(vector) != self.dimensions:
            raise ValueError(f"query vector has {len(vector)} dimensions; expected {self.dimensions}")
        if organization_id <= 0 or machine_id <= 0 or limit <= 0:
            raise ValueError("organization_id, machine_id, and limit must be positive")
        clauses = ["organization_id=?", "(machine_id=? OR machine_id=0)"]
        params: list[Any] = [organization_id, machine_id]
        if document_types:
            clauses.append(f"document_type IN ({','.join('?' for _ in document_types)})")
            params.extend(document_types)
        with self._connect() as connection:
            rows = connection.execute("SELECT * FROM document_chunks WHERE " + " AND ".join(clauses),
                                      params).fetchall()
        norm = math.sqrt(sum(value * value for value in vector))
        ranked = []
        for row in rows:
            stored = json.loads(row["embedding"])
            stored_norm = math.sqrt(sum(value * value for value in stored))
            score = (sum(a * b for a, b in zip(vector, stored, strict=True)) / (norm * stored_norm)
                     if norm and stored_norm else 0.0)
            ranked.append((score, row))
        ranked.sort(key=lambda pair: pair[0], reverse=True)
        return [RetrievedPassage(
            text=row["chunk_text"], document_id=row["document_id"], document_name=row["document_name"],
            machine_id=row["machine_id"] or None, page_start=row["page_start"], page_end=row["page_end"],
            similarity=float(score), document_type=row["document_type"], metadata=json.loads(row["metadata"]),
        ) for score, row in ranked[:limit]]
