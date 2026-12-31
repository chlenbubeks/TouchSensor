"""Summarize one TouchSensor benchmark or debug recording locally."""
import argparse
import re
from pathlib import Path

BENCH = re.compile(r"^#(\d+)\s+(.+?)\s+(OK|SLOW|ERROR(?: .+?)?|STOPPED|MEMORY|THERMAL|TIME_LIMIT|SOURCE_FAILED)\s+n=(\d+)/(\d+)\s+(.*)")
TRACE = re.compile(r"^(.+?)\s+n=(\d+)\s+(avg=.*)")
METRIC = re.compile(r"(?:^|\s)([A-Za-z][A-Za-z0-9]*)=(\d+(?:\.\d+)?)(?=\s|$)")
FIELDS = ("first", "avg", "p50", "p95", "over", "streamFallbacks", "mp4WallMs", "verifiedFrames")


def metrics(text):
    return {k: v for k, v in METRIC.findall(text) if k in FIELDS}


def summarize(text, top, order):
    if len(re.findall(r"^TouchSensor frame benchmark v", text, re.M)) > 1:
        raise ValueError("Separate the benchmark runs into individual files")
    sections = {"Scenes": {}, "Frame groups": {}, "Stages, FX and nodes": {}}
    active = None
    for line in text.splitlines():
        if line.startswith("-- "):
            active = line[3:].removesuffix(" --")
            continue
        row = BENCH.match(line)
        if row:
            num, name, status, count, target, tail = row.groups()
            label = f"#{num} {name}"
            previous = sections["Scenes"].get(num)
            if previous and previous[0] != label:
                raise ValueError(f"Different scenes have number {num}. Use one report per file")
            sections["Scenes"][num] = (label, status, int(count), target, metrics(tail))
        elif active in ("Frame groups", "Stages, FX and nodes"):
            row = TRACE.match(line)
            if row:
                name, count, tail = row.groups()
                sections[active][name] = (name, "", int(count), "", metrics(tail))
    if not any(sections.values()):
        raise ValueError("No complete benchmark rows or debug summary tables found")
    lines = ["Time in ms. Stage and effect timings overlap."]
    header = re.search(r"^Measured (\d+) frames · over (\d+)", text, re.M)
    if header:
        lines.append(f"Reported total: {header[2]}/{header[1]} over budget")
    copy = re.search(r"\bcopyMs=(\d+(?:\.\d+)?)", text)
    if copy:
        lines.append(f"File copy: {copy[1]} ms, separate from rendering")
    for title, table in sections.items():
        if not table:
            continue
        rows = list(table.values())
        if title == "Scenes":
            frames = sum(r[2] for r in rows)
            over = sum(int(r[4].get("over", 0)) for r in rows)
            lines.append(f"Visible rows: {len(rows)} runs, {over}/{frames} over budget")
            for label, status, count, target, values in rows:
                if status != "OK" or count < int(target):
                    lines.append(f"Partial: {label} {status} {count}/{target}")
        lines.append(f"{title} by {order}:")
        measured = [r for r in rows if order in r[4]]
        for label, status, count, _, values in sorted(measured, key=lambda x: -float(x[4][order]))[:top]:
            data = " ".join(f"{key}={values[key]}" for key in FIELDS if key in values)
            lines.append(f"  {label} n={count} {data}")
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", type=Path)
    parser.add_argument("--top", type=int, default=8)
    parser.add_argument("--by", choices=["avg", "p95"], default="p95")
    args = parser.parse_args()
    if args.top < 1:
        parser.error("--top must be positive")
    try:
        print(summarize(args.file.read_text(encoding="utf-8-sig"), args.top, args.by))
    except (OSError, ValueError) as err:
        parser.error(str(err))


if __name__ == "__main__":
    main()
