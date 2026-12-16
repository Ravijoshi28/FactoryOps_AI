from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

try:
    from dotenv import load_dotenv
except ModuleNotFoundError:
    pass
else:
    load_dotenv(Path(__file__).parents[2] / "demo" / ".env", override=False)
    load_dotenv(Path(__file__).parents[1] / ".env", override=False)


def _agent_path(value: str) -> Path:
    path = Path(value)
    return (path if path.is_absolute() else Path(__file__).parents[1] / path).resolve()


@dataclass(frozen=True)
class DocumentSettings:
    zilliz_uri: str = os.getenv("ZILLIZ_URI", "https://in03-55a0c9e19ef97c1.serverless.aws-eu-central-1.cloud.zilliz.com")
    zilliz_token: str = os.getenv("ZILLIZ_TOKEN", "")
    zilliz_username: str = os.getenv("ZILLIZ_USERNAME", os.getenv("DB_USERNAME", ""))
    zilliz_password: str = os.getenv("ZILLIZ_PASSWORD", os.getenv("DB_PASSWORD", ""))
    collection: str = os.getenv("ZILLIZ_COLLECTION", "factoryops_document_chunks")
    vector_backend: str = os.getenv("DOCUMENT_VECTOR_BACKEND", "zilliz").strip().lower()
    local_vector_db: Path = _agent_path(os.getenv("DOCUMENT_VECTOR_DB", "documents/factoryops_vectors.sqlite3"))
    embedding_model: str = os.getenv("EMBEDDING_MODEL", "sentence-transformers/all-MiniLM-L6-v2")
    embedding_dimensions: int = int(os.getenv("EMBEDDING_DIMENSIONS", "384"))
    chunk_size: int = int(os.getenv("DOCUMENT_CHUNK_SIZE", "1800"))
    chunk_overlap: int = int(os.getenv("DOCUMENT_CHUNK_OVERLAP", "240"))
    max_file_bytes: int = int(os.getenv("DOCUMENT_MAX_FILE_BYTES", str(100 * 1024 * 1024)))
    document_storage_root: Path = _agent_path(os.getenv("DOCUMENT_STORAGE_ROOT", "documents/input"))
    idempotency_db: Path = _agent_path(os.getenv("DOCUMENT_IDEMPOTENCY_DB", "processed_documents.sqlite3"))

    def __post_init__(self) -> None:
        if self.vector_backend not in {"local", "sqlite", "zilliz"}:
            raise ValueError("DOCUMENT_VECTOR_BACKEND must be 'local', 'sqlite', or 'zilliz'")
        if self.embedding_dimensions <= 0:
            raise ValueError("EMBEDDING_DIMENSIONS must be positive")

    @property
    def token(self) -> str:
        return self.zilliz_token or f"{self.zilliz_username}:{self.zilliz_password}"
