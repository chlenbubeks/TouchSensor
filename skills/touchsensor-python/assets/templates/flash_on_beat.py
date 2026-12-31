# @param strength 0.32 0 1
# @param every 4 1 16
if not timeline.beats:
    raise ValueError("Add beat markers first")
for at in timeline.beats[::int(params["every"])]:
    timeline.add_effect("Flash", at, params["strength"], 5)
