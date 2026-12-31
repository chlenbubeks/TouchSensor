# @param zoom 1.18 1 3
# @param frames 10 2 60
for at in (timeline.beats or [timeline.start]):
    timeline.key("zoom", at, params["zoom"])
    stop = min(timeline.end - 1, at + int(params["frames"]))
    if stop > at:
        timeline.key("zoom", stop, 1)
