"""Rebuild the small offline TouchSensor benchmark fixtures. Standard Python and ffmpeg only."""
import json
from math import cos, sin, tau
from pathlib import Path
from struct import pack
import subprocess
import zlib

dest = Path(__file__).resolve().parents[2] / 'app/src/main/assets/bench'
dest.mkdir(parents=True, exist_ok=True)

# A two-second silent source. Include reordering, a GOP boundary and 0-based timestamps.
for codec, opts in [('avc', ['-c:v', 'libx264', '-threads', '2']),
                    ('hevc', ['-c:v', 'libx265', '-x265-params', 'log-level=error:pools=2:frame-threads=1'])]:
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'lavfi', '-i',
                    'testsrc2=size=1024x576:rate=30:duration=2', '-an',
                    *opts, '-preset', 'fast', '-g', '30', '-bf', '3', '-crf', '26',
                    '-pix_fmt', 'yuv420p', '-color_primaries', 'bt709', '-color_trc', 'bt709',
                    '-colorspace', 'bt709', '-movflags', '+faststart', dest / (codec + '.mp4')], check=True)


# Procedural UV torus with a striped material. Embed the texture, no external dependencies.
def chunk(k, data):
    return pack('>I', len(data)) + k + data + pack('>I', zlib.crc32(k + data))


def stripe(x, y):
    v = (x + y * 2) % 32
    return bytes((255, 253, 226) if v < 2 else (17, 35, 77) if v < 7 else
                 (46, 237, 187) if v < 16 else (120, 107, 249) if v < 27 else (255, 122, 78))


rows = b''.join(b'\0' + b''.join(stripe(x, y) for x in range(128)) for y in range(128))
texture = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', pack('>IIBBBBB', 128,128,8,2,0,0,0))
           + chunk(b'IDAT', zlib.compress(rows)) + chunk(b'IEND', b''))
positions, normals, uv, indices = [], [], [], []
s, t = 64, 32
for i in range(s+1):
    u = i*tau/s
    for j in range(t+1):
        v = j*tau/t
        r = 1.32 + .53*cos(v)
        positions.extend((r*cos(u), .53*sin(v), r*sin(u)))
        normals.extend((cos(v)*cos(u), sin(v), cos(v)*sin(u)))
        uv.extend((i/s, j/t))
        if i < s and j < t:
            a = i*(t+1)+j
            b = a+t+1
            indices.extend((a, a+1, b, b, a+1, b+1))

data, views, accessors = bytearray(), [], []
for values, n, typ in [(positions,3,'VEC3'), (normals,3,'VEC3'), (uv,2,'VEC2'), (indices,1,'SCALAR')]:
    raw = pack('<' + ('H' if n == 1 else 'f') * len(values), *values)
    accessors.append(dict(bufferView=len(views), componentType=5123 if n==1 else 5126,
                          count=len(values)//n, type=typ))
    views.append(dict(buffer=0,byteOffset=len(data),byteLength=len(raw)))
    data.extend(raw)
accessors[0].update(min=[min(positions[k::3]) for k in range(3)],max=[max(positions[k::3]) for k in range(3)])
views.append(dict(buffer=0,byteOffset=len(data),byteLength=len(texture)))
data.extend(texture)
gltf = dict(asset=dict(version='2.0'),scene=0,scenes=[dict(nodes=[0])],nodes=[dict(mesh=0)],
            buffers=[dict(byteLength=len(data))],bufferViews=views,accessors=accessors,
            images=[dict(bufferView=4,mimeType='image/png')], textures=[dict(source=0)],
            materials=[dict(doubleSided=True,pbrMetallicRoughness=dict(
                baseColorTexture=dict(index=0),metallicFactor=0,roughnessFactor=.65))],
            meshes=[dict(primitives=[dict(attributes=dict(POSITION=0,NORMAL=1,TEXCOORD_0=2),
                                          indices=3,material=0)])])
header = json.dumps(gltf, separators=(',',':')).encode()
header += b' ' * (-len(header)%4)
data += b'\0' * (-len(data)%4)
(dest / 'orbit.glb').write_bytes(pack('<4sIII4s', b'glTF',2,28+len(header)+len(data),len(header),b'JSON')
                                 + header + pack('<I4s',len(data),b'BIN\0') + data)
