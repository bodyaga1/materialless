# Offline alpha-preserving package step for model renders. Requires Pillow, NumPy,
# and the official Intel Open Image Denoise CPU distribution (not shipped in the APK).
# For clean deterministic pixel frames use --clean-input. For a known source-derived
# Skippy pack, --packed-skippy refines framing and preserves every existing pose.
# Usage: OIDN_ROOT=/path/to/oidn LD_LIBRARY_PATH=/path/to/oidn/lib python Tools/pack_collectible_model.py end_crystal /tmp/model-renders /tmp/model-assets 96
import os,sys,time,ctypes as C,numpy as np
from PIL import Image,ImageSequence
from pathlib import Path
name, raw, output, frames=sys.argv[1:5]
flags=set(sys.argv[5:])
assert len(flags)<=1 and flags <= {'--clean-input','--packed-skippy'},flags
raw=Path(raw); output=Path(output); count=int(frames); output.mkdir(parents=True,exist_ok=True)
clean_dir=output/'clean'; clean_dir.mkdir(exist_ok=True)
if not flags:
 LIB=Path(os.environ['OIDN_ROOT'])/'lib/libOpenImageDenoise.so'
 lib=C.CDLL(str(LIB))
 P=C.c_void_p; S=C.c_size_t; I=C.c_int; T=C.c_char_p
 def fn(n,types,ret=None):
  f=getattr(lib,n); f.argtypes=types; f.restype=ret;return f
 dev=fn('oidnNewDevice',[I],P)(1)
 fn('oidnSetDeviceInt',[P,T,I])(dev,b'numThreads',2)
 fn('oidnCommitDevice',[P])(dev)
 filter=fn('oidnNewFilter',[P,T],P)(dev,b'RT')
 fn('oidnSetFilterBool',[P,T,C.c_bool])(filter,b'srgb',True)
 fn('oidnSetFilterInt',[P,T,I])(filter,b'quality',6)
 setimg=fn('oidnSetSharedFilterImage',[P,T,P,I,S,S,S,S,S])
 commit=fn('oidnCommitFilter',[P]); run=fn('oidnExecuteFilter',[P]); err=fn('oidnGetDeviceError',[P,C.POINTER(T)],I)
def clean(im):
 a=np.array(im.convert('RGBA'),dtype=np.float32)/255
 h,w=a.shape[:2]; alpha=a[:,:,3:4]
 # Denoise RGB, leave real model silhouette unchanged. Use alpha premultiplication
 # to avoid invisible background colors bleeding over transparent wire edges.
 rgb=np.ascontiguousarray(a[:,:,:3]*alpha,dtype=np.float32); output=np.empty_like(rgb)
 for key,img in [(b'color',rgb),(b'output',output)]:
  setimg(filter,key,img.ctypes.data,3,w,h,0,0,0)
 commit(filter); run(filter)
 msg=T(); e=err(dev,C.byref(msg))
 if e: raise RuntimeError(msg.value)
 a[:,:,:3]=np.where(alpha>.006,output/np.maximum(alpha,.006),a[:,:,:3])
 return Image.fromarray(np.uint8(np.clip(a*255+.5,0,255)),'RGBA')

def get(mode,i):
 target=clean_dir/f'{name}-{mode}-{i:03}.png'
 if not target.is_file():
  source=raw/f'{name}-{mode}-{i:03}.png'
  for retry in range(600):
   try:
    with Image.open(source) as source_im: source_im.load(); loaded=source_im.copy()
    break
   except (FileNotFoundError,OSError): time.sleep(.5)
  else: raise RuntimeError(f'Render never completed: {source}')
  im=loaded.convert('RGBA') if '--clean-input' in flags else clean(loaded)
  im.save(target)
 return Image.open(target).convert('RGBA')
if '--packed-skippy' in flags:
 assert name=='skippy'
 with Image.open(raw/f'{name}_detail.webp') as animated:
  loop=[frame.convert('RGBA').copy() for frame in ImageSequence.Iterator(animated)]
 yaw=[]
 for page in range(4):
  with Image.open(raw/f'{name}_detail_yaw_{page}.webp') as atlas:
   for j in range(12):
    x,y=(j%4)*320,(j//4)*320
    yaw.append(atlas.crop((x,y,x+320,y+320)).convert('RGBA'))
 assert len(loop)==count and len(yaw)==48
 # One common crop for every pose: enlarge all authored shapes equally,
 # never track individual bounding boxes (that would cancel the float).
 # Safe symmetric center crop verified against all 144 source frames.
 def refine(frame):
  frame=frame.crop((30,30,290,290)).resize((320,320),Image.Resampling.LANCZOS)
  arr=np.asarray(frame).astype(np.float32)/255
  rgb=arr[:,:,:3]
  luma=(rgb*np.array([.2126,.7152,.0722])).sum(2,keepdims=True)
  arr[:,:,:3]=np.clip((luma-.5)*1.10+.5+(rgb-luma)*1.12,0,1)
  return Image.fromarray((arr*255+.5).astype(np.uint8),'RGBA')
 for frame in loop+yaw:
  b=frame.getchannel('A').getbbox()
  assert b is not None and b[0]>=30 and b[1]>=30 and b[2]<=290 and b[3]<=290,b
 loop=[refine(frame) for frame in loop]
 yaw=[refine(frame) for frame in yaw]
else:
 loop=[get('loop',i) for i in range(count)]
 yaw=[get('yaw',i) for i in range(48)]
loop[0].save(output/f'{name}_detail.webp',format='WEBP',save_all=True,append_images=loop[1:],duration=[42 if i%3!=2 else 41 for i in range(count)],loop=0,quality=93,method=4,exact=True)
for page in range(4):
 atlas=Image.new('RGBA',(320*4,320*3))
 for j in range(12):
  atlas.paste(yaw[page*12+j],((j%4)*320,(j//4)*320))
 atlas.save(output/f'{name}_detail_yaw_{page}.webp',quality=93,method=4,exact=True)
for mode,ims in [('yaw',yaw),('loop',[loop[i*count//48] for i in range(48)])]:
 side=192
 atlas=Image.new('RGBA',(side*6,side*(len(ims)//6)))
 for i,im in enumerate(ims):
  atlas.paste(im.resize((side,side),Image.Resampling.LANCZOS),((i%6)*side,(i//6)*side))
 atlas.save(output/f'{name}_{mode}.webp',quality=93,method=4,exact=True)
# Static and manual yaw both use identical front/back camera pose.
yaw[0].save(output/f'materialless_badge_{name}.png',optimize=True)
yaw[24].save(output/f'materialless_badge_{name}_back.png',optimize=True)
print('COMPLETE',name,flush=True)
