---
name: touchsensor-plugins
description: Design and debug importable TouchSensor GLSL fragment shader nodes with a JSON manifest, typed uniforms, zero to four texture inputs, alpha handling and test cases.
---

# Ship a TouchSensor shader node

Target the **Plugins → Import JSON** flow in 1.71.5. Deliver a single UTF-8 `.plugin.json` file with inline `fragment`. For a folder import, `fragmentFile` can point to a shader in that folder.

## Start with the correct port count

| File | Purpose | Quick test |
| --- | --- | --- |
| [Orbit Rings](assets/orbit-rings.plugin.json) | Procedural source, 0 inputs | Change canvas aspect and freeze speed. Rings should stay circular. |
| [Luma Tint](assets/luma-tint.plugin.json) | Per-pixel effect, 1 input | Amount 0 should preserve input. Amount 1 should preserve alpha and replace chroma. |
| [Soft Wipe](assets/soft-wipe.plugin.json) | Moving boundary, 2 inputs | 0 shows A, 1 shows B. At 0.5 inspect the soft edge over transparency. |

Assign a fresh stable `id` for a new plugin. Preserve it when repairing one. Keep parameter and port order stable so existing indexed values keep their meaning.

## Manifest and shader contract

- Id matches `[A-Za-z0-9][A-Za-z0-9_.-]{0,63}`. Use labels of 1–96 characters. Keep the manifest within 128 Ki characters and the fragment within 24,000 characters.
- `inputs` lists 0–4 texture ports in order. `outputs` contains one texture port. Each port has a `name` and its `type` is `texture`. A procedural generator uses `[]`.
- `parameters` accepts up to 16 controls. Each has `name`, `uniform`, `type` and `default`. Float and int controls need useful `min`, `max` and `step`. Bool defaults are JSON booleans. A choice has 2–16 labels in `choices` and uses an integer index.
- Use GLSL ES 1.00 with a precision declaration, `varying vec2 vUv`, `texture2D` and `gl_FragColor`. The renderer supplies `uTime` in seconds, `uResolution` in pixels and samplers `uTexture0` through `uTexture3`. Declare the built-ins you use. Never redefine them as controls. Choose unique ASCII control names outside the `gl_` namespace.
- For a tint, preserve source alpha. For a dissolve, interpolate RGB multiplied by alpha and divide by mixed alpha only above a safe epsilon. Clamp computed UVs unless wrapping is intentional. Avoid division by zero, reversed smoothstep edges and data-dependent loop bounds on mobile.
- For an embedded `PLUGIN` node put the full manifest in `plugin`. Node `values` override parameter defaults by index.

## Verify and hand off

Serialize the shader string with a JSON encoder to preserve newlines. Parse JSON, match port numbers, check declared uniform types, then validate with `NodePlugin.fromJson` if source is available. Link the fragment against the app's vertex shader or compile the extracted fragment using a GLSL ES validator. Record which steps ran. Import and test a small composition with opaque, transparent and partially transparent pixels. Include suggested inputs, how to animate controls and expected endpoint behavior.
