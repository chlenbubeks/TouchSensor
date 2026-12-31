# @param amount 0.45 0 3
# @param blur 12 0 64
# Connect Audio Analyze to A, or use the timeline mix.
def process(ctx):
    low = max(ctx.inputs[0]["bass"], ctx.audio.get("bass", 0))
    high = max(ctx.inputs[0]["treble"], ctx.audio.get("treble", 0))
    return [1 + low * params["amount"], high * params["blur"], low, high]
