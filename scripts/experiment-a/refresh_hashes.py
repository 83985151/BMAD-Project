"""Refresh B private distribution hashes after review fixes; does not modify frozen inputs."""
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path

root = Path(__file__).resolve().parents[2]
files = []
for directory in ('scripts/experiment-a', 'docs/testing/experiment-a'):
    for path in sorted((root / directory).rglob('*')):
        if not path.is_file() or '__pycache__' in path.parts or path.name == 'hashes.json':
            continue
        data = path.read_bytes()
        files.append(dict(path=path.relative_to(root).as_posix(), bytes=len(data), sha256=hashlib.sha256(data).hexdigest()))
manifest = dict(generatedUtc=datetime.now(timezone.utc).isoformat(), baseline='b468371b810d51adca5665023e19b035185a9738', experimentExecuted=False, files=files)
(root / 'docs/testing/experiment-a/hashes.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
(root / 'docs/verification/B-experiment-a-readiness/tool-source-hashes.json').write_text(json.dumps(files, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
