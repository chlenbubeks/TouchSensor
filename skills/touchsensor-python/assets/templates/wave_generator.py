# @param frequency 0.6 0 8
# @param gain 1 0 4
# @param phase 0 0 1
def process(ctx):
    a = (ctx.time * params["frequency"] + params["phase"]) * math.pi * 2
    return [params["gain"] * math.sin(a + i * math.pi / 3) for i in range(6)]
