# @param rate 0.7 0.1 6
# @param amount 0.2 0 0.9
src = graph.create("Noise")
move = graph.create("Transform")
osc = graph.create("LFO")
osc.set(1, params["rate"])
graph.connect(src, move)
move.bind("scale", osc, "chan1", params["amount"], 1)
move.bind("rotation", osc, "chan1", 30, 0)
graph.output(move)
