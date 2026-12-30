import os,ctypes as C,re,struct,io,sys
import numpy as np
from pathlib import Path
from PIL import Image
os.environ['EGL_PLATFORM']='surfaceless';os.environ['LIBGL_ALWAYS_SOFTWARE']='1'
E=C.CDLL('libEGL.so.1');G=C.CDLL('libGLESv2.so.2')
I=C.c_int;U=C.c_uint;F=C.c_float;P=C.c_void_p;S=C.c_char_p
def bind(lib,name,result,*args):
 fn=getattr(lib,name);fn.restype=result;fn.argtypes=args;return fn
getDisplay=bind(E,'eglGetDisplay',P,P);initialize=bind(E,'eglInitialize',U,P,P,P)
choose=bind(E,'eglChooseConfig',U,P,P,P,I,P);surface=bind(E,'eglCreatePbufferSurface',P,P,P,P)
context=bind(E,'eglCreateContext',P,P,P,P,P);current=bind(E,'eglMakeCurrent',U,P,P,P,P)
d=getDisplay(None);major=I();minor=I();assert initialize(d,C.byref(major),C.byref(minor))
attrs=(I*19)(0x3040,0x40,0x3033,1,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3025,16,0x3031,0,0x3032,0,0x3038)
cfg=P();cnt=I();assert choose(d,attrs,C.byref(cfg),1,C.byref(cnt)) and cnt.value
atlas_mode=len(sys.argv)>3 and sys.argv[3]=='--atlas'
side=448 if atlas_mode else 768 if len(sys.argv)>3 and sys.argv[3]=='--thumbnails' else 560
surf=surface(d,cfg,(I*5)(0x3057,side,0x3056,side,0x3038))
ctx=context(d,cfg,None,(I*3)(0x3098,3,0x3038));assert surf and ctx and current(d,surf,surf,ctx)
def gl(n,r,*a):return bind(G,'gl'+n,r,*a)
create=gl('CreateShader',U,U);source=gl('ShaderSource',None,U,I,P,P);compile=gl('CompileShader',None,U);getshader=gl('GetShaderiv',None,U,U,P);info=gl('GetShaderInfoLog',None,U,I,P,P)
def shader(kind,src):
 sh=create(kind);txt=S(src.encode());source(sh,1,C.byref(txt),None);compile(sh);ok=I();getshader(sh,0x8B81,C.byref(ok))
 if not ok.value:
  log=C.create_string_buffer(4096);info(sh,4096,None,log);raise RuntimeError(log.value)
 return sh
base=Path(sys.argv[1]);java=(base/'TMessagesProj/src/main/java/app/exteraless/badges/ClaudeOrangeGpu.java').read_text()
vs,fs=[re.search(r'private static final String '+n+r' = """(.*?)""";',java,re.S).group(1).lstrip() for n in ('VERTEX','FRAGMENT')]
program=gl('CreateProgram',U)();attach=gl('AttachShader',None,U,U);attach(program,shader(0x8B31,vs));attach(program,shader(0x8B30,fs));gl('LinkProgram',None,U)(program);result=I();gl('GetProgramiv',None,U,U,P)(program,0x8B82,C.byref(result));assert result.value
gl('UseProgram',None,U)(program)
getu=gl('GetUniformLocation',I,U,S);loc={k:getu(program,k.encode()) for k in ('wool','model','projection','baseColor','properties','textured')}
u1=gl('Uniform1i',None,I,I);u4=gl('Uniform4fv',None,I,I,P);um=gl('UniformMatrix4fv',None,I,I,U,P)
u1(loc['wool'],0)
asset=(base/'TMessagesProj/src/main/assets/seals/claude_orange.mesh').read_bytes();_,count,length=struct.unpack_from('<4sII',asset)
tex=Image.open(io.BytesIO(asset[12:12+length])).convert('RGBA');t=np.array(tex)
tid=U();gl('GenTextures',None,I,P)(1,C.byref(tid));gl('BindTexture',None,U,U)(0xDE1,tid.value);gl('TexImage2D',None,U,I,I,I,I,I,U,U,P)(0xDE1,0,0x1908,tex.width,tex.height,0,0x1908,0x1401,t.ctypes.data)
param=gl('TexParameteri',None,U,U,I);param(0xDE1,0x2801,0x2703);param(0xDE1,0x2800,0x2601);gl('GenerateMipmap',None,U)(0xDE1)
genVAO=gl('GenVertexArrays',None,I,P);bindVAO=gl('BindVertexArray',None,U);genBuf=gl('GenBuffers',None,I,P);bindBuf=gl('BindBuffer',None,U,U);upload=gl('BufferData',None,U,C.c_ssize_t,P,U);attrib=gl('VertexAttribPointer',None,U,I,U,U,I,P);enableAttrib=gl('EnableVertexAttribArray',None,U)
pos=12+length;meshes=[]
for m in range(count):
 nv,ni,flags,*factors=struct.unpack_from('<III8f',asset,pos);pos+=44
 v=np.frombuffer(asset,dtype='<f4',count=nv*8,offset=pos);pos+=nv*32
 i=np.frombuffer(asset,dtype='<u2',count=ni,offset=pos);pos+=ni*2
 vao=U();genVAO(1,C.byref(vao));bindVAO(vao.value)
 vbo=U();genBuf(1,C.byref(vbo));bindBuf(0x8892,vbo.value);upload(0x8892,v.nbytes,v.ctypes.data,0x88E4)
 for index,n,offset in ((0,3,0),(1,3,12),(2,2,24)):
  enableAttrib(index);attrib(index,n,0x1406,0,32,P(offset))
 ibo=U();genBuf(1,C.byref(ibo));bindBuf(0x8893,ibo.value);upload(0x8893,i.nbytes,i.ctypes.data,0x88E4)
 meshes.append((vao.value,flags,ni,np.array(factors[:4],np.float32),np.array(factors[4:],np.float32)))
assert pos==len(asset)
enable=gl('Enable',None,U);disable=gl('Disable',None,U);depthmask=gl('DepthMask',None,U);draw=gl('DrawElements',None,U,I,U,P);blend=gl('BlendFunc',None,U,U)
viewport=gl('Viewport',None,I,I,I,I);clear=gl('Clear',None,U);color=gl('ClearColor',None,F,F,F,F);read=gl('ReadPixels',None,I,I,I,I,U,U,P);err=gl('GetError',U)
proj=np.diag([1.,1.,-.25,1.] if len(sys.argv)>3 else [.92,.92,-.25,1.]).astype(np.float32)
def uniform(loc,m):a=np.ascontiguousarray(m.T,dtype=np.float32);um(loc,1,0,a.ctypes.data)
def render(y,p):
 y,p=np.radians([y,-p]);cy,sy=np.cos(y),np.sin(y);cp,sp=np.cos(p),np.sin(p)
 model=np.array([[cy,0,sy,0],[0,1,0,0],[-sy,0,cy,0],[0,0,0,1]])@np.array([[1,0,0,0],[0,cp,-sp,0],[0,sp,cp,0],[0,0,0,1]])
 uniform(loc['projection'],proj);uniform(loc['model'],model)
 viewport(0,0,side,side);color(0,0,0,0);depthmask(1);clear(0x4000|0x100);enable(0xB71);disable(0xB44)
 for transparent in (False,True):
  if transparent:enable(0xBE2);blend(1,0x303);depthmask(0)
  else:disable(0xBE2)
  for vao,flags,count,c,props in meshes:
   if bool(flags&2)!=transparent:continue
   u4(loc['baseColor'],1,c.ctypes.data);u4(loc['properties'],1,props.ctypes.data);u1(loc['textured'],flags&1)
   bindVAO(vao);draw(4,count,0x1403,None)
 depthmask(1);disable(0xBE2);pixels=np.empty((side,side,4),np.uint8);read(0,0,side,side,0x1908,0x1401,pixels.ctypes.data)
 assert err()==0 and np.count_nonzero(pixels[:,:,3])>1000
 pixels=pixels[::-1].copy();a=pixels[:,:,3:4]/255.;pixels[:,:,:3]=np.clip(pixels[:,:,:3]/np.maximum(a,1/255),0,255).astype(np.uint8)
 return Image.fromarray(pixels)
out=Path(sys.argv[2])
if atlas_mode:
    out.mkdir(parents=True,exist_ok=True)
    for pitch in (0,-25,25):
        sheet=Image.new('RGBA',(224*12,224*6))
        for i in range(72):
            frame=render(i*5,pitch).resize((224,224),Image.Resampling.LANCZOS)
            sheet.paste(frame,((i%12)*224,(i//12)*224))
        sheet.save(out/f'claude_orange_{pitch}.webp',quality=94,method=4)
        print('Clean rendered atlas pitch',pitch,flush=True)
elif len(sys.argv)>3 and sys.argv[3]=='--thumbnails':
    out.mkdir(parents=True,exist_ok=True)
    for yaw,name in [(0,'materialless_badge_claude_orange.png'),(180,'materialless_badge_claude_orange_back.png')]:
        render(yaw,0).resize((512,512),Image.Resampling.LANCZOS).save(out/name)
    print('Clean front/back thumbnails from the same GPU shader',flush=True)
else:
    sheet=Image.new('RGBA',(side*3,side))
    for i,(y,p) in enumerate([(0,0),(38,19),(180,0)]):sheet.paste(render(y,p),(i*side,0))
    sheet.save(out)
    print('Mesa GLES3 compiled production shader and rendered 41292 triangles in three poses.')
