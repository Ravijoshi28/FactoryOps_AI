from __future__ import annotations

import os
from dataclasses import dataclass


@dataclass(frozen=True)
class DiagnosisSettings:
    model_provider: str = os.getenv("DIAGNOSIS_LLM_PROVIDER", "openai")
    model_name: str = os.getenv("DIAGNOSIS_LLM_MODEL", "")
    timeout_seconds: float = float(os.getenv("DIAGNOSIS_LLM_TIMEOUT_SECONDS", "30"))
    openai_base_url: str | None = os.getenv("OPENAI_BASE_URL") or None
    retrieval_limit: int = int(os.getenv("DIAGNOSIS_RETRIEVAL_LIMIT", "5"))
    min_similarity: float = float(os.getenv("DIAGNOSIS_MIN_SIMILARITY", "0.20"))
    max_context_chars: int = int(os.getenv("DIAGNOSIS_MAX_CONTEXT_CHARS", "10000"))

    def __post_init__(self) -> None:
        if self.retrieval_limit < 1 or self.retrieval_limit > 20:
            raise ValueError("DIAGNOSIS_RETRIEVAL_LIMIT must be in 1..20")
        if not 0.0 <= self.min_similarity <= 1.0:
            raise ValueError("DIAGNOSIS_MIN_SIMILARITY must be between 0 and 1")
        if self.max_context_chars < 500:
            raise ValueError("DIAGNOSIS_MAX_CONTEXT_CHARS must be at least 500")


def load_openai_key() -> str:
    key = os.getenv("OPENAI_API_KEY", "")
    if not key:
        raise ValueError("OPENAI_API_KEY must be configured before running the diagnosis agent")
    return key
