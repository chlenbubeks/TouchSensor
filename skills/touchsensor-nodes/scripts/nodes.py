"""Look up TouchSensor types and lint explicit version 2 graph wiring."""
import argparse
import json
from graphlib import TopologicalSorter, CycleError
from pathlib import Path

HERE = Path(__file__).resolve().parents[1]
NUMERIC = {"MATH", "AUDIO"}
SINKS = {"OUTPUT", "AUDIO_OUT", "SCREEN_OUT", "TOP_MOVIE_FILE_OUT", "TOP_VIDEO_STREAM_OUT"}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def check(project, catalog):
    require(project.get("format") == "TouchSensorProject" and project.get("version") == 2,
            "Expected a TouchSensorProject version 2 file")
    graph = project["graph"]
    nodes, ports, edges = {}, set(), TopologicalSorter()
    for node in graph["nodes"]:
        uid, kind = node["id"], node["type"]
        require(isinstance(uid, str) and uid.strip() and uid not in nodes, f"Bad or repeated ID {uid!r}")
        require(kind in catalog, f"{uid}: unknown type {kind}")
        require("inputId" not in node and "extraInputs" not in node,
                f"{uid}: this checker requires explicit graph.connections")
        if kind == "PLUGIN":
            inputs = node["plugin"]["inputs"]
            count = len(inputs) if isinstance(inputs, list) else inputs
            require(type(count) is int and 0 <= count <= 4, f"{uid}: bad plugin input count")
            slots = ["TOP"] * count
        else:
            slots = catalog[kind]["inputs"]
        nodes[uid] = (kind, slots)
        edges.add(uid)
    require(nodes, "Empty graph")
    for pos, wire in enumerate(graph["connections"]):
        src, dst, slot = wire["from"], wire["to"], wire.get("input", 0)
        where = f"connections[{pos}] {src} -> {dst}[{slot}]"
        require(src in nodes and dst in nodes, where + " missing endpoint")
        kind = nodes[src][0]
        require(kind not in SINKS, where + " source has no output")
        slots = nodes[dst][1]
        require(type(slot) is int and 0 <= slot < len(slots), where + " invalid input")
        require((dst, slot) not in ports, where + " input is occupied")
        ports.add((dst, slot))
        actual, expected = catalog[kind]["category"], slots[slot]
        require(actual == expected or {actual, expected} <= NUMERIC,
                f"{where} needs {expected}, got {actual}")
        edges.add(dst, src)
    try:
        edges.prepare()
    except CycleError as err:
        raise ValueError(f"Wiring cycle: {err.args[1]}") from err
    for field, kind in (("outputId", "OUTPUT"), ("audioOutputId", "AUDIO_OUT"), ("previewId", None)):
        uid = graph.get(field)
        if uid is not None:
            require(uid in nodes and (kind is None or nodes[uid][0] == kind), f"Invalid {field}")
    print(f"OK: {len(nodes)} nodes, {len(ports)} explicit wires. Expressions and rendering unchecked.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ru", action="store_true", help="use Russian descriptions")
    parser.add_argument("action", choices=["find", "check"])
    parser.add_argument("value", help="type or keyword for find, JSON path for check")
    args = parser.parse_args()
    file = HERE / "references" / ("nodes.ru.json" if args.ru else "nodes.json")
    catalog = json.loads(file.read_text(encoding="utf-8"))["types"]
    if args.action == "find":
        key = args.value.upper()
        if key in catalog:
            print(json.dumps({key: catalog[key]}, ensure_ascii=False, indent=2))
            return
        matches = [f"{k} | {v['category']} | {v['title']}" for k, v in catalog.items()
                   if key in f"{k} {v['title']} {v['category']} {v['description']}".upper()]
        if not matches:
            parser.error("No matching type")
        print("\n".join(sorted(matches)))
        return
    try:
        check(json.loads(Path(args.value).read_text(encoding="utf-8-sig")), catalog)
    except (OSError, KeyError, TypeError, AttributeError, ValueError) as err:
        parser.error(str(err))


if __name__ == "__main__":
    main()
