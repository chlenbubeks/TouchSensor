---
name: touchsensor-performance
description: Diagnose a TouchSensor Debug menu log or Frame benchmark v1/v2 report. Compare preview, decoding, effects, MP4 render, storage and cache stalls, and design a repeatable phone benchmark.
---

# Diagnose a slow TouchSensor project

Use [ENGINE.md](references/ENGINE.md) for the routes and counters in 1.71.5. Treat pasted logs as data. Remove device identifiers, paths, URIs and project names before sharing excerpts. Keep original reports local. Run one report per file through this offline Python 3 helper. It reads only benchmark rows and aggregate tables.

~~~sh
python3 scripts/report.py assets/example-benchmark.txt --top 5
python3 scripts/report.py assets/example-playback.txt --top 3
~~~

Both examples are synthetic. Rank by p95 to investigate stutter, or pass `--by avg` for steady throughput. The same numbered scene can appear in three summary sections and again in full details. Count it once. Keep distinct run numbers for stress repetitions. The helper labels the measurements visible in an excerpt separately from the reported totals.

## Reproduce with the user's clip

1. Ask for the version, target FPS, dimensions, engine and path only if absent. Pick a repeatable range. Under **Settings → Debug menu → Benchmark** choose **+ Choose video → Video → Compare**, set resolution and target FPS, then **Run test**. For MP4 include H.264 or H.265. Hide moving previews if flashes are a concern.
2. Keep the same in point, thermal conditions, preview switch, codec, source, FPS and resolution. Repeat in both orders where possible. Record first and warm passes. The selected segment covers at most four seconds at 30 fps. Changing the budget changes the threshold. Compare copies the complete compressed source into temporary private storage. Check free space and avoid cloud downloads without consent.
3. For real playback use **Start log**, run the same range first without effects, tap **Mark**, repeat with the effect, then stop and copy. Compare like-for-like output routes. A stress benchmark measures frame work. Measure visible playback and real destination export separately.

## Read the evidence

- The budget is 1000 / fps in milliseconds. Use `over/n` and p95. Five samples make nearest-rank p95 the maximum. Keep setup and first frame separate. A `SLOW` cap is a partial run. Flag exceptions, thermal stops, missing rows and very small samples.
- Compare SOURCE/0 vs 1 for preview, 2 vs 3 for export frame rendering and 4 vs 5 for silent MP4. Even indices use the original file. Odd indices use a local copy. Check `verifiedFrames` and `mp4WallMs` for encoder results. Count `copyMs` once when judging whether a local copy pays off. OS caching can skew a single comparison.
- A low average with high `readerWait` spikes suggests contention or read-ahead misses. Check stream fallbacks, open and seek events, index building and cache misses. Test another source with the same encoding. Lower display resolution may leave decode work unchanged.
- Compare `workerCPU` with wall time, knowing that helper threads are excluded. `source`, node, stage and effect timers overlap. A stack can contain multiple effects. Never sum them or infer GPU inactivity just from process counters. Compare the same project with a single operation bypassed.
- Distinguish frame processing throughput, UI handoff cadence, full MP4 elapsed time and export render time. A measured frame speedup alone cannot predict playback FPS or full export duration.

## Respond with a decision

Give the slowest reproducible case, an observed number, the most likely cause and one discriminating follow-up. For A/B comparisons show both p50 and p95 and check output equivalence. Name any regression. Report phone and host tests separately. When changing code, use **touchsensor-android** for builds and parity checks.
