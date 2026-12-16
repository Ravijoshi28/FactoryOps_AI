from __future__ import annotations

from pathlib import Path
from urllib.parse import unquote, urlparse


class LocalPDFSource:
    """Development-only file source constrained to one configured directory."""
    def __init__(self, root: Path):
        self.root = root.resolve()

    def resolve(self, source_uri: str) -> Path:
        windows_path = len(source_uri) >= 3 and source_uri[0].isalpha() and source_uri[1:3] in (":\\", ":/")
        parsed = urlparse(source_uri) if not windows_path else None
        if parsed is not None and parsed.scheme not in ("", "file"):
            raise ValueError("local PDF mode accepts only file paths and file:// URIs")
        raw_path = source_uri
        if parsed is not None and parsed.scheme == "file":
            raw_path = unquote(parsed.path)
            if len(raw_path) >= 3 and raw_path[0] == "/" and raw_path[1].isalpha() and raw_path[2] == ":":
                raw_path = raw_path[1:]
        candidate = Path(raw_path)
        if not candidate.is_absolute():
            candidate = self.root / candidate
        candidate = candidate.resolve()
        try:
            candidate.relative_to(self.root)
        except ValueError as exc:
            raise ValueError("PDF source must be inside DOCUMENT_STORAGE_ROOT") from exc
        if not candidate.is_file():
            raise FileNotFoundError("PDF source file does not exist")
        if candidate.suffix.lower() != ".pdf":
            raise ValueError("Only PDF documents are supported")
        return candidate
