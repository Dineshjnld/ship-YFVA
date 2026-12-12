# Measurements

| Operation | Samples | p50 | p95 |
| --- | ---: | ---: | ---: |
| Authenticated operator snapshot over loopback HTTP | 50 | 14.27 ms | 20.20 ms |
| Cold-process local classification, three CPU threads | 8 | 3.24 s | 4.76 s |
| Authorized physical device discovery | 20 | 61.84 ms | 79.83 ms |

The Windows host uses an Intel Core i5-11300H. The gateway process used 28.3 MiB working set in a single sample, excluding the browser, ADB, model process and Android apps. The benchmark reports nearest-rank p95 and median elapsed time. It does not estimate mobile network latency or telephone quality.

The fallback classified a video search, a note and a job search in two repeated series. A fourth money-transfer request exposed a model classification error during development. The deterministic grounding check rejects the resulting job-search proposal. Both repetitions returned clarification after the fix. The sample is too small to estimate general accuracy. The fallback never supplies executable arguments.

Reproduce from the repository root using the Windows secrets helper, then run the benchmark with the gateway already running.

~~~powershell
.\scripts\keys.ps1
.venv\Scripts\python scripts/benchmark.py --model
~~~

[Raw benchmark output](benchmark-results.json) · [Physical Android timings](ANDROID_EVIDENCE.md) · [Hosted conversation evidence](../elevenlabs/README.md)
