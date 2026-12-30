"""Host test for the exact GL ES 2 shader pair. Needs Mesa, EGL_KHR_image and external OES."""
from ctypes import (CDLL, c_int as I, c_void_p as P, c_char_p as S, c_float as F,
                    CFUNCTYPE, byref, create_string_buffer, cast)
import os, re
from pathlib import Path
os.environ['EGL_PLATFORM']='surfaceless'
os.environ['LIBGL_ALWAYS_SOFTWARE']='1'
lib=CDLL("libEGL.so.1")
lib.eglGetProcAddress.argtypes=[S]
lib.eglGetProcAddress.restype=P

def fn(name, ret, *args):
    ptr=lib.eglGetProcAddress(name.encode())
    assert ptr, name
    return CFUNCTYPE(ret,*args)(ptr)

def gl(name,*args,ret=None):
    return fn("gl"+name,ret,*args)

d=fn("eglGetDisplay",P,P)(None)
assert d and fn("eglInitialize",I,P,P,P)(d,None,None)
cfg=P()
n=I()
attrs=(I*13)(0x3033,1,0x3040,4,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038)
assert fn("eglChooseConfig",I,P,P,P,I,P)(d,attrs,byref(cfg),1,byref(n)) and n.value
ctx=fn("eglCreateContext",P,P,P,P,P)(d,cfg,None,(I*3)(0x3098,2,0x3038))
surface=fn("eglCreatePbufferSurface",P,P,P,P)(d,cfg,(I*5)(0x3057,4,0x3056,4,0x3038))
assert ctx and surface and fn("eglMakeCurrent",I,P,P,P,P)(d,surface,surface,ctx)
print(gl("GetString",I,ret=S)(0x1f01).decode())
java=(Path(__file__).resolve().parents[2]/'app/src/main/java/com/nodeframe/mobile/WindowBridge.java').read_text()
vertex,fragment=re.findall(r'String (?:VERTEX|FRAGMENT)="""\s*(.*?)"""',java,re.S)
oes,tex=0x8D65,0x0DE1

def shader(kind,src):
    obj=gl("CreateShader",I,ret=I)(kind)
    text=S(src.encode())
    gl("ShaderSource",I,I,P,P)(obj,1,byref(text),None)
    gl("CompileShader",I)(obj)
    gl("GetShaderiv",I,I,P)(obj,0x8b81,byref(n))
    if not n.value:
        msg=create_string_buffer(16384)
        gl("GetShaderInfoLog",I,I,P,P)(obj,len(msg),None,msg)
        raise AssertionError(msg.value)
    return obj

def program(movie):
    f=fragment
    if movie:
        f='#extension GL_OES_EGL_image_external : require\n'+f.replace('sampler2D','samplerExternalOES')
    p=gl("CreateProgram",ret=I)()
    for k,s in [(0x8B31,vertex),(0x8B30,f)]:
        gl("AttachShader",I,I)(p,shader(k,s))
    gl("BindAttribLocation",I,I,S)(p,0,b'point')
    gl("LinkProgram",I)(p)
    gl("GetProgramiv",I,I,P)(p,0x8B82,byref(n))
    assert n.value
    gl("UseProgram",I)(p)
    return lambda name:gl("GetUniformLocation",I,S,ret=I)(p,name.encode())

def texture(target):
    name=I()
    gl("GenTextures",I,P)(1,byref(name))
    gl("BindTexture",I,I)(target,name)
    for key,val in [(0x2801,0x2601),(0x2800,0x2601),(0x2802,0x812F),(0x2803,0x812f)]:
        gl("TexParameteri",I,I,I)(target,key,val)
    return name.value

a,b,c,e=[bytes(t+(255,)) for t in [(255,0,0),(0,255,0),(0,0,255),(255,255,0)]]
original=texture(tex)
gl("TexImage2D",I,I,I,I,I,I,I,I,S)(tex,0,0x1908,2,2,0,0x1908,0x1401,a+b+c+e)
handle=fn("eglCreateImageKHR",P,P,P,I,P,P)(d,ctx,0x30B1,original,(I*3)(0x30d2,1,0x3038))
assert handle
texture(oes)
gl("EGLImageTargetTexture2DOES",I,P)(oes,handle)
positions=(F*8)(-1,-1,1,-1,-1,1,1,1)
gl("EnableVertexAttribArray",I)(0)
gl("VertexAttribPointer",I,I,I,I,I,P)(0,2,0x1406,0,0,positions)
gl("Disable",I)(0x0bd0)
gl("Viewport",I,I,I,I)(0,0,2,2)
for movie in [False,True]:
    u=program(movie)
    gl("Uniform1i",I,I)(u("frame"),0)
    gl("Uniform4f",I,F,F,F,F)(u("box"),1,1,0,0)
    bitmap=[float(x) for x in re.search(r'BITMAP_ST=\{([^}]+)',java)[1].split(',')]
    st=(F*16)(*([1,0,0,0,0,-1,0,0,0,0,1,0,0,1,0,1] if movie else bitmap))
    gl("UniformMatrix4fv",I,I,I,P)(u("st"),1,0,st)
    for capture in [False,True]:
        gl("Uniform1f",I,F)(u("flip"),1 if capture else -1)
        for coeff,out in [((1,0,0,1),a+b+c+e),((0,1,-1,0),c+a+e+b),
                          ((-1,0,0,-1),e+c+b+a),((0,-1,1,0),b+e+a+c)]:
            gl("Uniform4f",I,F,F,F,F)(u("basis"),*coeff)
            gl("DrawArrays",I,I,I)(5,0,4)
            pixel=create_string_buffer(16)
            gl("ReadPixels",I,I,I,I,I,I,P)(0,0,2,2,0x1908,0x1401,pixel)
            actual=pixel.raw if capture else pixel.raw[8:]+pixel.raw[:8]
            assert not gl("GetError",ret=I)()
            assert actual==out,(movie,capture,coeff,actual.hex(),out.hex())
print("PASS GL ES window shaders, external OES and bitmap, four rotations, output and preview pixels")
