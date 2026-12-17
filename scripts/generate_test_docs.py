#!/usr/bin/env python3
"""Generate sample Elasticsearch/OpenSearch documents in NDJSON Dump, JSON, and CSV formats."""

import argparse
import csv
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
import random


SERVICES = ["auth-api", "checkout-svc", "search-gateway", "billing-worker", "inventory-api"]
ENVS = ["prod", "staging", "dev"]
LEVELS = ["INFO", "WARN", "ERROR", "DEBUG"]
REGIONS = ["us-east-1", "us-west-2", "eu-west-1", "ap-south-1"]
STATUS_CODES = [200, 200, 200, 201, 204, 400, 401, 404, 429, 500, 503]


def build_doc(i: int, base_time: datetime, rng: random.Random) -> tuple[str, dict]:
    doc_id = f"doc-{i:06d}"
    ts = (base_time + timedelta(seconds=i * 3)).isoformat()
    status = rng.choice(STATUS_CODES)
    level = "ERROR" if status >= 500 else ("WARN" if status >= 400 else rng.choice(["INFO", "DEBUG"]))
    service = rng.choice(SERVICES)
    latency_ms = rng.randint(5, 1200) if status < 500 else rng.randint(800, 5000)

    doc = {
        "timestamp": ts,
        "service": service,
        "environment": rng.choice(ENVS),
        "region": rng.choice(REGIONS),
        "level": level,
        "status": status,
        "latency_ms": latency_ms,
        "user_id": f"user-{rng.randint(1, 500):04d}",
        "host": f"{service}-{rng.randint(1, 12):02d}.internal",
        "message": f"Handled request #{i} on {service} with status {status}",
    }
    return doc_id, doc


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate test documents for import & indexing.")
    parser.add_argument("--count", type=int, default=10_000, help="Number of documents to generate")
    parser.add_argument("--index", type=str, default="test-logs", help="Target index name for NDJSON dump")
    parser.add_argument("--out-dir", type=Path, default=Path("test-data"), help="Output directory")
    parser.add_argument("--seed", type=int, default=42, help="Random seed")
    args = parser.parse_args()

    args.out_dir.mkdir(parents=True, exist_ok=True)
    rng = random.Random(args.seed)
    base_time = datetime(2026, 12, 1, 0, 0, 0, tzinfo=timezone.utc)

    ndjson_path = args.out_dir / f"{args.index}-{args.count}.ndjson"
    json_path = args.out_dir / f"{args.index}-{args.count}.json"
    csv_path = args.out_dir / f"{args.index}-{args.count}.csv"

    fieldnames = [
        "_id", "timestamp", "service", "environment", "region",
        "level", "status", "latency_ms", "user_id", "host", "message"
    ]

    with (
        ndjson_path.open("w", encoding="utf-8", newline="\n") as f_ndjson,
        json_path.open("w", encoding="utf-8", newline="\n") as f_json,
        csv_path.open("w", encoding="utf-8", newline="") as f_csv,
    ):
        csv_writer = csv.DictWriter(f_csv, fieldnames=fieldnames)
        csv_writer.writeheader()
        f_json.write("[\n")

        for i in range(1, args.count + 1):
            doc_id, doc = build_doc(i, base_time, rng)

            # 1. NDJSON Dump (bulk action + _source)
            meta = {"index": {"_index": args.index, "_id": doc_id}}
            f_ndjson.write(json.dumps(meta, separators=(",", ":")) + "\n")
            f_ndjson.write(json.dumps(doc, separators=(",", ":")) + "\n")

            # 2. JSON array
            json_obj = {"_id": doc_id, "_source": doc}
            if i > 1:
                f_json.write(",\n")
            f_json.write(json.dumps(json_obj, separators=(",", ":")))

            # 3. CSV
            csv_row = {"_id": doc_id, **doc}
            csv_writer.writerow(csv_row)

        f_json.write("\n]\n")

    print(f"Generated {args.count} docs in {args.out_dir.resolve()}:")
    for p in (ndjson_path, json_path, csv_path):
        print(f"  - {p.name} ({p.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
