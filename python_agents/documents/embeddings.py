from __future__ import annotations

import hashlib
import math
import re
from collections.abc import Sequence
from typing import Protocol


class EmbeddingProvider(Protocol):
    @property
    def dimensions(self) -> int: ...

    def embed(self, texts: Sequence[str]) -> list[list[float]]: ...


class SentenceTransformerProvider:
    def __init__(self, model_name: str, dimensions: int):
        self.model_name = model_name
        self._dimensions = dimensions
        try:
            from sentence_transformers import SentenceTransformer
        except ModuleNotFoundError as exc:
            raise RuntimeError("Install local embedding dependencies with: pip install -r requirements.txt") from exc
        self._model = SentenceTransformer(model_name)
        actual = self._model.get_sentence_embedding_dimension()
        if actual != dimensions:
            raise ValueError(f"Embedding model dimension {actual} does not match configured dimension {dimensions}")

    @property
    def dimensions(self) -> int:
        return self._dimensions

    def embed(self, texts: Sequence[str]) -> list[list[float]]:
        if not texts:
            return []
        vectors = self._model.encode(list(texts), normalize_embeddings=True, convert_to_numpy=True,
                                     show_progress_bar=False)
        return vectors.tolist() if hasattr(vectors, "tolist") else [list(vector) for vector in vectors]


class FeatureHashEmbeddingProvider:
    """Small dependency-free lexical embeddings for local semantic-style search.

    This is intentionally deterministic and requires no model download or external API.
    It combines word and character n-gram features so manuals remain searchable when
    the hosted embedding service or model registry is unavailable.
    """
    _TOKEN = re.compile(r"[a-z0-9]+(?:[._-][a-z0-9]+)*", re.IGNORECASE)

    def __init__(self, dimensions: int = 384):
        if dimensions <= 0:
            raise ValueError("embedding dimensions must be positive")
        self._dimensions = dimensions

    @property
    def dimensions(self) -> int:
        return self._dimensions

    def embed(self, texts: Sequence[str]) -> list[list[float]]:
        return [self._embed_one(text) for text in texts]

    def _embed_one(self, text: str) -> list[float]:
        vector = [0.0] * self._dimensions
        normalized = text.lower()
        tokens = self._TOKEN.findall(normalized)
        features = [(token, 1.0) for token in tokens]
        # Character trigrams help match minor spelling and formatting differences.
        compact = re.sub(r"\s+", " ", normalized)
        features.extend((f"~{compact[index:index + 3]}", 0.25)
                        for index in range(max(0, len(compact) - 2)))
        for feature, weight in features:
            digest = hashlib.blake2b(feature.encode("utf-8"), digest_size=8).digest()
            number = int.from_bytes(digest, "little")
            index = number % self._dimensions
            vector[index] += weight if number & (1 << 63) else -weight
        norm = math.sqrt(sum(value * value for value in vector))
        return [value / norm for value in vector] if norm else vector
