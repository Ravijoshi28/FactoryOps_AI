"""Run one diagnosis from a backend-supplied context JSON file."""
from __future__ import annotations

import argparse
import json
import logging
import uuid
from pathlib import Path

from documents.config import DocumentSettings
from documents.embeddings import FeatureHashEmbeddingProvider, SentenceTransformerProvider
from documents.local_vector_store import SQLiteVectorStore
from documents.retrieval import DocumentRetrievalService

from .agent import build_diagnosis_graph
from .config import DiagnosisSettings
from .llm import create_diagnosis_model
from .models import IncidentContext


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("context_json", type=Path, help="JSON containing a validated full incident context")
    args = parser.parse_args()
    logging.basicConfig(level="INFO", format="%(asctime)s %(levelname)s %(name)s %(message)s")

    context = IncidentContext.model_validate_json(args.context_json.read_text(encoding="utf-8"))
    doc_settings = DocumentSettings()
    if doc_settings.vector_backend in {"local", "sqlite"}:
        embeddings = FeatureHashEmbeddingProvider(doc_settings.embedding_dimensions)
        store = SQLiteVectorStore(doc_settings.local_vector_db, doc_settings.embedding_dimensions)
    elif doc_settings.vector_backend == "zilliz":
        try:
            embeddings = SentenceTransformerProvider(doc_settings.embedding_model, doc_settings.embedding_dimensions)
        except (ImportError, RuntimeError, OSError) as exc:
            logging.getLogger("factoryops.diagnosis.cli").warning(
                "Transformer embeddings unavailable (%s); using local SQLite retrieval", exc)
            embeddings = FeatureHashEmbeddingProvider(doc_settings.embedding_dimensions)
            store = SQLiteVectorStore(doc_settings.local_vector_db, doc_settings.embedding_dimensions)
        else:
            from documents.vector_store import ZillizVectorStore
            store = ZillizVectorStore(doc_settings.zilliz_uri, doc_settings.token, doc_settings.collection,
                                      doc_settings.embedding_dimensions)
    else:
        raise ValueError("DOCUMENT_VECTOR_BACKEND must be 'local', 'sqlite', or 'zilliz'")
    retrieval = DocumentRetrievalService(embeddings, store)
    graph = build_diagnosis_graph(retrieval, create_diagnosis_model(), DiagnosisSettings())
    result = graph.invoke({"context": context, "correlation_id": str(uuid.uuid4())})["final_diagnosis"]
    print(json.dumps(result.to_api_dict(), indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
