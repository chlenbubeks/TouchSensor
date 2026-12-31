# @param frames 10 2 120
# Select the second of two adjacent clips.
timeline.transition(int(params["frames"]))
timeline.marker(timeline.start, "Dissolve")
