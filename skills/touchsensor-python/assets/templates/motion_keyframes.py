# @param angle 8 0 180
# @param drift 0.12 0 0.5
# @param steps 6 2 32
steps = int(params["steps"])
for i in range(steps + 1):
    phase = i / steps
    at = timeline.start + int(phase * (timeline.end - timeline.start - 1))
    timeline.key("angle", at, math.sin(phase * math.pi * 2) * params["angle"])
    timeline.key("x", at, (2 * phase - 1) * params["drift"])
