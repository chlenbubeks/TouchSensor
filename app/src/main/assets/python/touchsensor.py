# TouchSensor scripting API 1. No files, Java objects or handles cross the VM boundary.
import math
import json

_data = json.loads(_packet)
params = _data.get("params", {})
_edits = []

class Context:
    def __init__(self, data):
        self.frame = data.get("frame", 0)
        self.fps = data.get("fps", 30)
        self.time = self.frame / self.fps
        self.width = data.get("width", 0)
        self.height = data.get("height", 0)
        self.inputs = data.get("inputs", [])
        self.audio = data.get("audio", {})
        self.params = params

ctx = Context(_data)

def _emit(*cmd):
    if len(_edits) >= 2048:
        raise ValueError("Maximum 2048 operations per run")
    _edits.append(cmd)

class Node:
    def __init__(self, identifier):
        self.id = identifier
    def set(self, slot, value):
        _emit("set", self.id, slot, value)
    def bind(self, slot, source, channel="chan1", gain=1, offset=0):
        _emit("bind", self.id, slot, source.id, channel, gain, offset)
    def __getitem__(self, name):
        return _data.get("signals", {})[self.id][name]
    def _scale(self, v):
        self.set("scale", v)
    def _size(self, v):
        self.set("size", v)
    scale = property(None, _scale)
    size = property(None, _size)

def op(name):
    return Node(name)

class Graph:
    def __init__(self):
        self.nodes = _data.get("nodes", [])
        self.selected = op(_data.get("selected", ""))
    def create(self, kind, name="", x=None, y=None):
        node = op("$" + str(len(_edits)))
        _emit("create", node.id, kind, name, x, y)
        return node
    def connect(self, source, target, port=0):
        _emit("connect", source.id, target.id, port)
    def output(self, source):
        _emit("output", source.id)

graph = Graph()

class Timeline:
    def __init__(self):
        self.beats = _data.get("beats", [])
        self.markers = _data.get("markers", [])
        self.clips = _data.get("clips", [])
        self.tracks = _data.get("tracks", [])
        self.selected = _data.get("selected", "")
        self.start = _data.get("start", 0)
        self.end = _data.get("end", 0)
    def split(self, at):
        _emit("split", at)
    def add_effect(self, name, at, strength=1, duration=8):
        _emit("effect", name, at, strength, duration)
    def key(self, parameter, at, value):
        _emit("key", parameter, at, value)
    def marker(self, at, label="Python"):
        _emit("marker", at, label)
    def transition(self, duration=8):
        _emit("transition", duration)
    def track(self, number):
        _emit("track", number)
    def select(self, clip_id):
        _emit("select", clip_id)

timeline = Timeline()
