# @param scale 8 1 40
# @param radius 4 0 32
noise = graph.create("Noise")
blur = graph.create("Blur")
noise.set(0, params["scale"])
blur.size = params["radius"]
graph.connect(noise, blur)
graph.output(blur)
print("Noise > Blur > Output")
