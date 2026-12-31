---
name: touchsensor-python
description: Write or adapt MicroPython scripts for TouchSensor API 1. Use for Python MATH signals, audio-reactive controls, graph-building macros, automated beat cuts, effect placement, keyframes and baking.
---

# Script inside TouchSensor

Read the matching section of the [API guide](references/Python.md) or [русская версия](references/Python.ru.md). These files describe the isolated VM in 1.71.5. Use the user's language for instructions. Return an editable UTF-8 `.py` file, the correct menu and one test with an expected result.

## Choose exactly one entry point per script

| Intent | Where to run | Working examples |
| --- | --- | --- |
| Calculate numbers on every frame | Nodes → MATH → Python → Python / Bake | [Wave](assets/templates/wave_generator.py), [Audio](assets/templates/audio_reactive.py), [Random keys](assets/templates/random_animation.py) |
| Modify an existing graph once | Nodes → ☰ → Scripting · Python | [Bindings](assets/templates/parameter_linker.py), [Noise and blur](assets/templates/procedural_graph.py), [GEO array](assets/templates/geo_array.py) |
| Edit a selected clip | Timeline or Cut Edit → ⋯ → Scripting · Python | [Beat cuts](assets/templates/auto_beat_cut.py), [Shake](assets/templates/beat_shake.py), [Flash](assets/templates/flash_on_beat.py), [Zoom](assets/templates/auto_zoom.py), [Motion keys](assets/templates/motion_keyframes.py), [Transitions](assets/templates/transition_builder.py) |

### Per-frame signals

Declare up to six `# @param name default min max` controls. Return one through six finite numeric channels. The namespace starts clean on each call. Use `ctx.time` in seconds, `ctx.frame` and `ctx.fps` for deterministic poses. The VM supplies `math` and `params`. Use a constant input for the first check.

~~~python
# @param amplitude 0.1 0 0.5
def process(ctx):
    pulse = math.sin(2 * math.pi * ctx.time)
    return [1 + params["amplitude"] * pulse, pulse * 12]
~~~

Name the node Pulse. Bind Transform scale to `Pulse.chan1` and rotation to `Pulse.chan2`. At 60 fps check frames 0, 15 and 45 for scale 1, 1.1 and 0.9. For frequency response connect Audio Analyze to port 0 and use `ctx.inputs[0]["bass"]`. In a timeline `ctx.audio` supplies the clip environment. Inspect [Phase](assets/python-phase.touchsensor.json) or [Pulse](assets/python-pulse.touchsensor.json) before embedding code in a project.

### Editing macros

Run actions at the top level. Work from the snapshot supplied at editor open. Validate selections and handle empty beat lists. Use literal node names for `op`, zero-based indices for graph ports and absolute frames for Timeline actions. `timeline.end` is exclusive. Never split the first frame. Keep changes under 2,048 edits, 128 created nodes and 256 grouped effects. Discuss how repeated Apply would affect existing keys and duplicates.

### Safety and verification

Keep scripts within 64 KiB and the VM heap of 4 MiB. Budget 120 ms for a frame or 2.2 seconds for actions. Files, network, OS calls, pip and external modules are unavailable. Review text before authorizing it. Imported code needs user consent. Test on a copy, inspect the changes, and use Apply for a single undoable edit. For signals, compare Test at several playhead positions, then use Bake to store samples if requested. Rebake after changing timing or inputs. Mark syntax-only checks separately from an actual VM run.
