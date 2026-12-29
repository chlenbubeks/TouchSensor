# Portable TouchSensor guide

Generate one HTML file from the original bilingual Markdown walkthroughs, the verified node catalogs, both SKILL files and eight editable examples, including Pulse Cut with audio and the silent Sunset Line project. It has no network dependencies. The mobile reader works with JavaScript enabled.

The 1.67 edition covers 36 workflows, 162 node types and 980 parameter slots in each language. The two Markdown guides retain their original Guide-1.6 filenames for existing links.

Run from the root with Python 3.9 or later.

```bash
python3 tools/guide/build.py build/TouchSensor-1.67-Guide.html
```

The static version includes a still from the North Ridge Timeline project. To embed the optional six-second silent preview, run the [landscape sample renderer](../export-check/README.md#version-161-coverage) and add `--film build/landscapes/North-Ridge.mp4` to the build command.

For an optional DOM test, use Node 20 or later with `jsdom@26.1.0`. The checker executes the supplied HTML. Use it only with your own trusted output.

```bash
npm install --prefix build/guide-test --no-audit --no-fund --ignore-scripts jsdom@26.1.0
NODE_PATH="$PWD/build/guide-test/node_modules" node tools/guide/check.cjs build/TouchSensor-1.67-Guide.html
```

It checks both languages, categories, IDs, choices of nodes, JSON fragments, workflow search, download routing and the exact bytes of all thirteen attachments. Actual file saving depends on the browser's local download permissions.

