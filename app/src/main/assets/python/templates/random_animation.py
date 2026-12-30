# @param rate 4 0.1 30
# @param seed 11 1 99
# Seek-safe pseudo-random movement.
def process(ctx):
    tick = int(ctx.time * params["rate"])
    seed = int(params["seed"])
    def point(j):
        return ((j * 7919 + seed * 97) ** 3 % 65521) / 32760 - 1
    return [point(tick + 101 * k) for k in range(3)]
