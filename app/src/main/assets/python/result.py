if _data.get("mode") == "signal":
    _value = process(ctx)
    if isinstance(_value, (float, int)):
        _value = [_value]
    if not isinstance(_value, (list, tuple)) or not 1 <= len(_value) <= 6:
        raise ValueError("process(ctx) must return one to six numbers")
    if _edits:
        raise ValueError("Use an action script to edit a project")
    _response = json.dumps({"channels": [float(x) for x in _value]})
else:
    _response = json.dumps({"edits": _edits})
