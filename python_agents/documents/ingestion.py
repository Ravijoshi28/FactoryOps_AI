from __future__ import annotations

import hashlib
import json
import logging
import tempfile
from collections import OrderedDict
from pathlib import Path

from .chunker import TextChunker
from .embeddings import EmbeddingProvider
from .models import DocumentChunk, DocumentMetadata
from .pdf_extractor import PDFTextExtractor
from .vector_store import chunk_rows

logger = logging.getLogger("factoryops.documents.ingestion")


class DocumentIngestionService:
    def __init__(self, extractor: PDFTextExtractor, chunker: TextChunker,
                 embeddings: EmbeddingProvider, store,
                 embedding_batch_size: int = 32):
        if embedding_batch_size <= 0:
            raise ValueError("embedding_batch_size must be positive")
        if embeddings.dimensions != store.dimensions:
            raise ValueError("embedding provider dimensions do not match vector collection")
        self.extractor = extractor
        self.chunker = chunker
        self.embeddings = embeddings
        self.store = store
        self.embedding_batch_size = embedding_batch_size

    def ingest_pdf(self, source: str | Path, metadata: DocumentMetadata) -> int:
        source = Path(source)
        # Validate the full PDF before replacing an existing document version.
        for _ in self.extractor.iter_pages(source):
            pass

        chunk_stream = self.chunker.chunk_pages(self.extractor.iter_pages(source), metadata)
        total = 0
        # Stage vectors on disk so large manuals do not require all extracted text or vectors in RAM.
        with tempfile.SpooledTemporaryFile(mode="w+t", max_size=8 * 1024 * 1024,
                                           encoding="utf-8", newline="\n") as staged:
            batch: list[DocumentChunk] = []
            embedding_cache: OrderedDict[str, list[float]] = OrderedDict()
            for chunk in chunk_stream:
                batch.append(chunk)
                if len(batch) >= self.embedding_batch_size:
                    total += self._stage_batch(batch, staged, embedding_cache)
                    batch = []
            if batch:
                total += self._stage_batch(batch, staged, embedding_cache)
            if total == 0:
                raise ValueError("PDF did not contain any indexable text")

            staged.seek(0)
            rows = (json.loads(line) for line in staged)
            self.store.replace_document(metadata.document_id, metadata.organization_id, rows)

        logger.info("Ingested document documentId=%s organizationId=%s chunks=%s",
                    metadata.document_id, metadata.organization_id, total)
        return total

    def _stage_batch(self, chunks: list[DocumentChunk], staged,
                     cache: OrderedDict[str, list[float]]) -> int:
        keys = [hashlib.sha256(chunk.text.encode("utf-8")).hexdigest() for chunk in chunks]
        unique_texts: dict[str, str] = {}
        for key, chunk in zip(keys, chunks, strict=True):
            if key in cache:
                cache.move_to_end(key)
            else:
                unique_texts.setdefault(key, chunk.text)
        unique_keys = list(unique_texts)
        vectors = self.embeddings.embed([unique_texts[key] for key in unique_keys])
        if len(vectors) != len(unique_keys):
            raise RuntimeError("embedding provider returned an unexpected number of vectors")
        for key, vector in zip(unique_keys, vectors, strict=True):
            if len(vector) != self.embeddings.dimensions:
                raise RuntimeError("embedding provider returned a vector with the wrong dimensions")
            cache[key] = vector
            cache.move_to_end(key)
            while len(cache) > 512:
                cache.popitem(last=False)
        for key in keys:
            if key in cache:
                cache.move_to_end(key)
        rows = chunk_rows(chunks, [cache[key] for key in keys])
        for row in rows:
            staged.write(json.dumps(row, ensure_ascii=False, separators=(",", ":")) + "\n")
        return len(chunks)


def make_ingestion_service(settings) -> DocumentIngestionService:
    if settings.vector_backend in {"local", "sqlite"}:
        from .embeddings import FeatureHashEmbeddingProvider
        from .local_vector_store import SQLiteVectorStore
        embeddings = FeatureHashEmbeddingProvider(settings.embedding_dimensions)
        store = SQLiteVectorStore(settings.local_vector_db, settings.embedding_dimensions)
    elif settings.vector_backend == "zilliz":
        from .embeddings import FeatureHashEmbeddingProvider, SentenceTransformerProvider
        from .local_vector_store import SQLiteVectorStore
        try:
            embeddings = SentenceTransformerProvider(settings.embedding_model, settings.embedding_dimensions)
        except (ImportError, RuntimeError, OSError) as exc:
            # On locked-down Windows hosts Transformers' compiled `regex` extension can
            # be blocked by Application Control. Keep local document processing usable.
            if isinstance(exc, ValueError):
                raise
            import logging
            logging.getLogger("factoryops.documents.ingestion").warning(
                "Transformer embeddings unavailable (%s); using local SQLite feature hashing", exc)
            embeddings = FeatureHashEmbeddingProvider(settings.embedding_dimensions)
            return DocumentIngestionService(
                PDFTextExtractor(max_file_bytes=settings.max_file_bytes),
                TextChunker(settings.chunk_size, settings.chunk_overlap), embeddings,
                SQLiteVectorStore(settings.local_vector_db, settings.embedding_dimensions))
        from .vector_store import ZillizVectorStore
        store = ZillizVectorStore(settings.zilliz_uri, settings.token, settings.collection,
                                  settings.embedding_dimensions)
    else:
        raise ValueError("DOCUMENT_VECTOR_BACKEND must be 'local', 'sqlite', or 'zilliz'")
    return DocumentIngestionService(
        PDFTextExtractor(max_file_bytes=settings.max_file_bytes),
        TextChunker(settings.chunk_size, settings.chunk_overlap), embeddings, store)
