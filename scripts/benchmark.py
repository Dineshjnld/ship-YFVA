"""Measure the configured local system without sending a device mutation."""

import argparse
import json
import math
import os
from pathlib import Path
import statistics
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from backend.fallback import classify


def timed(run, count):
    samples = []
    outcomes = []
    for i in range(count):
        start = time.perf_counter()
        result = run(i)
        samples.append(round((time.perf_counter() - start) * 1000, 2))
        if result is not None:
            outcomes.append(result)
    return {
        "n": count,
        "p50_ms": round(statistics.median(samples), 2),
        "p95_ms": sorted(samples)[math.ceil(0.95 * count) - 1],
        "outcomes": outcomes,
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", action="store_true")
    opts = parser.parse_args()
    request = urllib.request.Request(
        "http://127.0.0.1:8765/operator/state",
        headers={"X-Operator-Key": os.environ["OMNIDOT_OPERATOR_KEY"]},
    )

    def read(_):
        with urllib.request.urlopen(request, timeout=3) as response:
            response.read()

    report = {"operator_snapshot_loopback": timed(read, 50)}
    if opts.model:
        commands = [
            "Find videos on YouTube",
            "Create a note",
            "Find jobs in Hyderabad",
            "Transfer money",
        ]
        report["lazy_cpu_classification"] = timed(
            lambda i: classify(commands[i % 4]), 8
        )
    print(json.dumps(report, indent=2))
