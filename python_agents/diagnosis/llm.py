from __future__ import annotations

import os
from typing import Protocol

from .models import DiagnosisDraft


class StructuredDiagnosisModel(Protocol):
    def invoke(self, system_prompt: str, user_prompt: str) -> DiagnosisDraft: ...


class OpenAIStructuredDiagnosisModel:
    def __init__(self, model: str, api_key: str, timeout_seconds: float, base_url: str | None = None):
        if not model.strip() or not api_key.strip():
            raise ValueError("LLM_MODEL and OPENAI_API_KEY must be configured")
        if timeout_seconds <= 0:
            raise ValueError("LLM_TIMEOUT_SECONDS must be positive")
        try:
            from openai import OpenAI
        except ModuleNotFoundError as exc:
            raise RuntimeError("Install the diagnosis dependencies from requirements.txt") from exc
        options = {"api_key": api_key, "timeout": timeout_seconds, "max_retries": 0}
        if base_url:
            options["base_url"] = base_url
        self.client = OpenAI(**options)
        self.model = model

    def invoke(self, system_prompt: str, user_prompt: str) -> DiagnosisDraft:
        completion = self.client.chat.completions.parse(
            model=self.model,
            messages=[{"role": "system", "content": system_prompt},
                      {"role": "user", "content": user_prompt}],
            response_format=DiagnosisDraft,
        )
        parsed = completion.choices[0].message.parsed
        if parsed is None:
            raise RuntimeError("LLM returned no structured diagnosis")
        return parsed


def create_diagnosis_model() -> StructuredDiagnosisModel:
    provider = os.getenv("DIAGNOSIS_LLM_PROVIDER", "openai").strip().lower()
    if provider != "openai":
        raise ValueError(f"Unsupported DIAGNOSIS_LLM_PROVIDER: {provider}")
    model = os.getenv("DIAGNOSIS_LLM_MODEL", "").strip()
    api_key = os.getenv("OPENAI_API_KEY", "")
    timeout = float(os.getenv("DIAGNOSIS_LLM_TIMEOUT_SECONDS", "30"))
    base_url = os.getenv("OPENAI_BASE_URL") or None
    return OpenAIStructuredDiagnosisModel(model, api_key, timeout, base_url)
