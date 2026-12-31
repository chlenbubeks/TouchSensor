# @param strength 0.65 0 2
# @param frames 9 1 60
if not timeline.beats:
    raise ValueError("Add beat markers first")
for at in timeline.beats:
    timeline.add_effect("Shake", at, params["strength"], int(params["frames"]))
