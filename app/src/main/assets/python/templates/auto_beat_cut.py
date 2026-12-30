# @param every 2 1 16
beats = timeline.beats[::int(params["every"])]
if not beats:
    raise ValueError("Add beat markers first")
for at in beats:
    if timeline.start < at:
        timeline.split(at)
print("Beat positions", len(beats))
