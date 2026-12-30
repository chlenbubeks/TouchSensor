# @param count 7 2 32
# @param spin 17 -90 90
box = graph.create("GEO_BOX")
for i in range(3):
    box.set(i, 0.36)
copies = graph.create("GEO_COPY")
copies.set(0, int(params["count"]))
copies.set(1, 0.43)
copies.set(6, params["spin"])
view = graph.create("GEO_RENDER")
graph.connect(box, copies)
graph.connect(copies, view)
graph.output(view)
