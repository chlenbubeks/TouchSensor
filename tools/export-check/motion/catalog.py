"""Bundle the MotionCatalog frame previews into an offline HTML and portable Timeline ZIP."""
import base64
import io
import json
from pathlib import Path
import sys
import zipfile

from PIL import Image


def gallery(root, expected):
    items = json.loads((root / "catalog.json").read_text(encoding="utf-8"))
    assert len(items) == expected
    for item in items:
        clip = root / (item["id"] + ".webp")
        item["motion"] = base64.b64encode(clip.read_bytes()).decode("ascii")
        with Image.open(clip) as image:
            assert image.size == (320, 180) and image.n_frames > 1
            image.seek(min(20, image.n_frames - 1))
            buf = io.BytesIO()
            image.save(buf, format="WEBP", quality=90)
            item["still"] = base64.b64encode(buf.getvalue()).decode("ascii")
    return items


def write_projects(archive, items, names, count):
    for i, item in enumerate(items):
        directory = names[i // count]
        name = f"{directory}/TS-{item['id']}.touchsensor.json"
        archive.writestr(name, json.dumps(item["project"], ensure_ascii=False, indent=2) + "\n")


def main():
    if len(sys.argv) != 5:
        raise SystemExit("usage: catalog.py cards/ sets/ Motion.html Motion.zip")
    cards, sets, result, archive = map(Path, sys.argv[1:])
    graphics, scenes = gallery(cards, 112), gallery(sets, 24)
    template = Path(__file__).with_suffix(".html").read_text(encoding="utf-8")
    payload = json.dumps([scenes, graphics], ensure_ascii=False).replace("<", r"\u003c")
    result.write_text(template.replace("__MOTION_DATA__", payload), encoding="utf-8")
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as z:
        write_projects(z, scenes, [
            "Scenes/01 Titles", "Scenes/02 Worlds", "Scenes/03 Overlays", "Scenes/04 Audio and data",
        ], 6)
        write_projects(z, graphics, [
            "Graphics/01 Text", "Graphics/02 Shapes", "Graphics/03 Patterns", "Graphics/04 Info",
            "Graphics/05 Kinetic type", "Graphics/06 Particles", "Graphics/07 Backgrounds",
            "Graphics/08 Symbols", "Graphics/09 HUD", "Graphics/10 Audio", "Graphics/11 Lines",
            "Graphics/12 Charts", "Graphics/13 Captions", "Graphics/14 3D",
        ], 8)


if __name__ == "__main__":
    main()
