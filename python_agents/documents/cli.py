from __future__ import annotations

import argparse
import json
import logging
from dataclasses import asdict

from .config import DocumentSettings
from .ingestion import make_ingestion_service
from .local_source import LocalPDFSource
from .models import DocumentMetadata
from .retrieval import DocumentRetrievalService


def main() -> None:
    parser = argparse.ArgumentParser(description="FactoryOps document ingestion and retrieval")
    commands = parser.add_subparsers(dest="command", required=True)
    ingest = commands.add_parser("ingest", help="ingest one local machine document PDF")
    ingest.add_argument("--file", required=True, help="PDF path inside DOCUMENT_STORAGE_ROOT")
    ingest.add_argument("--document-id", required=True)
    ingest.add_argument("--organization-id", required=True, type=int)
    ingest.add_argument("--machine-id", type=int, help="omit for organization-wide documents")
    ingest.add_argument("--document-type", default="MACHINE_MANUAL")
    ingest.add_argument("--document-name", required=True)
    retrieve = commands.add_parser("retrieve", help="retrieve relevant document passages")
    retrieve.add_argument("--organization-id", required=True, type=int)
    retrieve.add_argument("--machine-id", required=True, type=int)
    retrieve.add_argument("--query", required=True)
    retrieve.add_argument("--limit", type=int, default=5)
    retrieve.add_argument("--document-type", action="append", dest="document_types")

    args = parser.parse_args()
    logging.basicConfig(level="INFO", format="%(asctime)s %(levelname)s %(name)s %(message)s")
    settings = DocumentSettings()
    ingestion = make_ingestion_service(settings)

    if args.command == "ingest":
        path = LocalPDFSource(settings.document_storage_root).resolve(args.file)
        metadata = DocumentMetadata(
            document_id=str(args.document_id), organization_id=args.organization_id,
            machine_id=args.machine_id, document_type=args.document_type,
            document_name=args.document_name, source_uri=str(path),
        )
        print(json.dumps({"documentId": metadata.document_id,
                          "chunks": ingestion.ingest_pdf(path, metadata)}))
        return

    retrieval = DocumentRetrievalService(ingestion.embeddings, ingestion.store)
    passages = retrieval.retrieve(args.organization_id, args.machine_id, args.query,
                                  args.limit, args.document_types)
    print(json.dumps([asdict(passage) for passage in passages], default=str, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
