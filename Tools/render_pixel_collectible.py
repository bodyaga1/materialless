# Offline transparent renderer for supplied pixel-textured collectible GLBs.
# Uses real mesh triangles, UVs and animation channels, not a generated image.
# Usage: python Tools/render_pixel_collectible.py source.glb /tmp/model-renders [end_crystal|golden_apple|totem]
# Golden Apple uses the original Orchard GLB geometry/UVs and the exact
# purple glint position/direction/phase authored in the paired .blend.
# Pack with Tools/pack_collectible_model.py NAME RAW OUTPUT COUNT --clean-input (already antialiased).
from pathlib import Path
import math, struct,json,io,sys,os
os.environ.setdefault('OPENBLAS_NUM_THREADS','1')
import numpy as np
from PIL import Image,ImageFilter
from math import sin,cos
kind=sys.argv[3] if len(sys.argv)>3 else 'end_crystal'
APPLE=kind=='golden_apple'
TOTEM=kind=='totem'
assert kind in ('end_crystal','golden_apple','totem'), kind
b=Path(sys.argv[1]).read_bytes();l,k=struct.unpack_from('<I4s',b,12);j=json.loads(b[20:20+l]);blob=b[28+l:]
def arr(aid):
 a=j['accessors'][aid];v=j['bufferViews'][a['bufferView']]
 dtype={5126:'<f4',5125:'<u4',5123:'<u2',5121:'u1'}[a['componentType']]
 d={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[a['type']]
 return np.frombuffer(blob,dtype=dtype,count=a['count']*d,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(-1,d).copy()
tex=[]
for i in j['images']:
 v=j['bufferViews'][i['bufferView']];pos=v.get('byteOffset',0)
 tex.append(np.asarray(Image.open(io.BytesIO(blob[pos:pos+v['byteLength']])).convert('RGBA')).astype(np.float32)/255)
mesh={}
for ni,node in enumerate(j['nodes']):
 if 'mesh' in node:
  prim=j['meshes'][node['mesh']]['primitives'][0]; a=prim['attributes'];mesh[ni]=(arr(a['POSITION']),arr(a['TEXCOORD_0']),arr(prim['indices']).reshape(-1,3),prim['material'])
channels=[]
for a in j.get('animations',[]):
 for c in a['channels']:
  s=a['samplers'][c['sampler']]
  channels.append((c['target']['node'],c['target']['path'],arr(s['input']).ravel(),arr(s['output'])))
def norm(v):return v/max(1e-8,np.linalg.norm(v))
def rotation(q):
 x,y,z,w=norm(q)
 return np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],[2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],[2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]],np.float32)
def TRS(d):
 if 'matrix' in d:return np.array(d['matrix'],np.float32).reshape(4,4).T
 M=np.eye(4,dtype=np.float32);M[:3,:3]=rotation(np.array(d.get('rotation',[0,0,0,1]),np.float32))*np.array(d.get('scale',[1,1,1]));M[:3,3]=d.get('translation',[0,0,0]);return M
def sample(t,keys,values,path):
 i=max(0,min(len(keys)-2,int(np.searchsorted(keys,t,side='right')-1))); f=np.clip((t-keys[i])/max(1e-7,keys[i+1]-keys[i]),0,1);u=values[i];v=values[i+1]
 if path=='rotation':
  if np.dot(u,v)<0:v=-v
  dot=np.clip(np.dot(norm(u),norm(v)),-1,1)
  if dot<.9995:
   theta=math.acos(dot);return (sin((1-f)*theta)*u+sin(f*theta)*v)/sin(theta)
  return norm((1-f)*u+f*v)
 return u*(1-f)+v*f
def worlds(t, phase):
 nodes=[dict(n) for n in j['nodes']]
 for idx,path,keys,values in channels:nodes[idx][path]=sample(t,keys,values,path)
 if TOTEM:
  nodes[15]['translation']=[0,.5+.035*sin(phase),0]
  a=math.radians(8)*sin(phase);nodes[15]['rotation']=[0,sin(a/2),0,cos(a/2)]
 elif not APPLE: nodes[4]['translation'] = nodes[38]['translation'] = [0, 1.49+.060*math.sin(phase), 0]
 out={}
 def rec(idx,parent):
  m=parent@TRS(nodes[idx]);out[idx]=m
  for x in nodes[idx].get('children',[]):rec(x,m)
 for idx in j['scenes'][j.get('scene',0)]['nodes']:rec(idx,np.eye(4,dtype=np.float32))
 return out
# pixel-perfect texture raster; actual imported triangle/UV geometry, no generative assets.
N=480;M=320;COUNT=72 if APPLE or TOTEM else 96
L=norm(np.array([.6,.8,.9]));L2=norm(np.array([-.65,.4,-.7]))
class Raster:
 def __init__(self,zoom=3.15,targety=1.22,ang=0,phase=0):
  theta=math.radians((24 if APPLE else 12 if TOTEM else 31.6)+ang); target=np.array([0,targety,0],np.float32); eye=target+np.array([8.25*sin(theta),2.85,8.25*cos(theta)],np.float32); self.phase=phase
  self.f=norm(target-eye);self.r=norm(np.cross(self.f,[0,1,0]));self.u=norm(np.cross(self.r,self.f));self.eye=eye;self.target=target;self.zoom=zoom
  self.rgb=np.empty((N,N,3),np.float32)
  self.rgb.fill(0)
  self.glow=np.zeros_like(self.rgb);self.z=np.full((N,N),np.inf,np.float32)
 def project(self,v):
  diff=v-self.target
  return np.stack((N/2+diff@self.r*N/self.zoom,N/2-diff@self.u*N/self.zoom,(v-self.eye)@self.f),axis=1)
 def draw_mesh(self,verts,uv,tri,mat,m,boost=1.0):
  v=verts@m[:3,:3].T+m[:3,3];screen=self.project(v)
  for inds in tri:
   self.tri(v[inds],screen[inds],uv[inds],mat,boost)
 def tri(self,v,p,uv,mat,boost):
  xmin=max(0,math.floor(p[:,0].min()));xmax=min(N-1,math.ceil(p[:,0].max()));ymin=max(0,math.floor(p[:,1].min()));ymax=min(N-1,math.ceil(p[:,1].max()))
  if xmin>xmax or ymin>ymax:return
  a,b,c=p;den=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
  if abs(den)<1e-6:return
  ys,xs=np.ogrid[ymin:ymax+1,xmin:xmax+1];x=xs+.5;y=ys+.5
  w0=((b[1]-c[1])*(x-c[0])+(c[0]-b[0])*(y-c[1]))/den
  w1=((c[1]-a[1])*(x-c[0])+(a[0]-c[0])*(y-c[1]))/den;w2=1-w0-w1
  z=w0*a[2]+w1*b[2]+w2*c[2];buf=self.z[ymin:ymax+1,xmin:xmax+1]
  mask=(w0>=-1e-5)&(w1>=-1e-5)&(w2>=-1e-5)&(z<buf)
  if not mask.any():return
  normal=norm(np.cross(v[1]-v[0],v[2]-v[0]))
  if np.dot(normal,self.f)>0:normal=-normal
  light=.48+.40*max(0,np.dot(normal,L))+.18*max(0,np.dot(normal,L2))
  tx=tex[mat];u=np.clip((w0*uv[0,0]+w1*uv[1,0]+w2*uv[2,0])*tx.shape[1],0,tx.shape[1]-1).astype(int);vv=np.clip((w0*uv[0,1]+w1*uv[1,1]+w2*uv[2,1])*tx.shape[0],0,tx.shape[0]-1).astype(int);px=tx[vv,u]
  alpha=px[...,3]*(.25 if mat==0 and not (APPLE or TOTEM) else 1);mask &= alpha>.049
  if not mask.any():return
  base=px[...,:3]
  if APPLE:
   # Preserve the source pixel texture and EnchantedApple.blend's exact
   # position-dot/cosine^8 phase, with controlled display exposure.
   pos=w0[...,None]*v[0]+w1[...,None]*v[1]+w2[...,None]*v[2]
   band=np.maximum(0,np.cos(pos@np.array([-6.635,10.053,4.122])+self.phase))**8
   diffuse=np.clip(.28+.84*light,.66,1.12)
   lit=base*diffuse
   # Source glint tint in linear color, transformed into bounded display RGB.
   linear=lit**2.2+band[...,None]*np.array([1.10,.42,3.40])*.13
   color=np.clip(linear,0,1.2)**(1/2.2)*243
   glow=np.zeros_like(color)
  elif TOTEM:
   # Gold and emerald use original texture + emissive mask; directional
   # diffuse and a restrained metal highlight keep the pixel-art facets.
   em=tex[2][vv,u,:3]*np.array([.24,1,.48])*.85
   diffuse=np.clip(.18+.83*light,.55,1.10)
   spec=.14*max(0,np.dot(normal,norm(L-self.f)))**15
   rgb=base*diffuse+spec*(.28+.5*tex[1][vv,u,2,None]) + em*.16
   eye=np.clip(em[...,1,None],0,1)*.36
   color=np.clip(rgb*(1-eye)+eye*np.array([.78,.98,.79]),0,1)*255
   glow=em*44
  elif mat==0:
   color=(base*np.array([.86,.94,1])*light*.66+np.array([.23,.27,.32]))*255
   glow=np.broadcast_to(np.array([10,25,48])*boost,(*mask.shape,3))
  elif mat==1:
   # Preserve the original magenta-core glyph mask, with glowing pink rather than red.
   color=np.broadcast_to(np.array([245,94,189])*(.73+.24*light)*min(1.25,boost),(*mask.shape,3))
   glow=np.broadcast_to(np.array([95,20,78])*boost,(*mask.shape,3))
  elif mat==2:
   color=(base*np.array([.55,.16,.53])*light*.8+np.array([.18,.035,.15])*min(1.4,boost))*255
   glow=base*np.array([75,0,60])*boost
  elif mat==3:
   color=(base*np.array([.92,.82,1.10])*light+.125)*255
   glow=np.zeros((*mask.shape,3))
  else:
   color=np.broadcast_to(np.array([248,122,218])*(.87+.13*light)*min(1.16,boost),(*mask.shape,3))
   glow=np.broadcast_to(np.array([115,30,95])*min(1.6,boost),(*mask.shape,3))
  color=np.minimum(color,255);buf[mask]=z[mask];self.rgb[ymin:ymax+1,xmin:xmax+1][mask]=color[mask];self.glow[ymin:ymax+1,xmin:xmax+1][mask]=glow[mask]
 def image(self):
  # Keep glow inside actual surface silhouette. Correct alpha-aware high quality sampling.
  glow=Image.fromarray(np.uint8(np.clip(self.glow,0,255)),'RGB')
  bloom=np.asarray(glow.filter(ImageFilter.GaussianBlur(2))).astype(np.float32)*.22
  alpha=np.isfinite(self.z).astype(np.uint8)*255
  im=Image.fromarray(np.uint8(np.clip(self.rgb+bloom,0,255)),'RGB').convert('RGBA')
  im.putalpha(Image.fromarray(alpha))
  return im.resize((M,M),Image.Resampling.LANCZOS)
def render(t,yaw):
  phase=math.tau*t
  w=worlds(t*6,phase)
  r=Raster(zoom=1.54 if APPLE else 1.23 if TOTEM else 3.13,targety=(.47-.035*sin(phase)) if APPLE else .5 if TOTEM else 1.31,ang=yaw,phase=phase)
  for idx,(v,uv,tri,mat) in mesh.items():
    r.draw_mesh(v,uv,tri,mat,w[idx],1+.1*sin(phase)**2)
  return r.image()
def clearance(t):
  w=worlds(t*6,math.tau*t)
  bounds={}
  for idx,(v,uv,tri,mat) in mesh.items():
    verts=v@w[idx][:3,:3].T+w[idx][:3,3]
    bounds[idx]=(verts[:,1].min(),verts[:,1].max())
  return min(bounds[x][0] for x in (7,10,13,15,40))-max(bounds[x][1] for x in bounds if x not in (7,10,13,15,40))
def export(job):
  mode,i,out=job
  path=out/f'{kind}-{mode}-{i:03}.png'
  if path.exists():return
  render(i/COUNT if mode=='loop' else 0,i*360/48 if mode=='yaw' else i*360/COUNT if APPLE else 0).save(path)
if __name__=='__main__':
  from concurrent.futures import ProcessPoolExecutor
  out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
  if not (APPLE or TOTEM):
    min_gap=min(clearance(i/COUNT) for i in range(COUNT))
    assert min_gap>0,min_gap
    print('Positive gap between base and hovering crystal:',min_gap,flush=True)
  jobs=[(mode,i,out) for mode,n in [('loop',COUNT),('yaw',48)] for i in range(n)]
  with ProcessPoolExecutor(max_workers=min(4,os.cpu_count() or 1)) as pool:
    for _ in pool.map(export,jobs):pass
  print(kind,'frames complete:',len(jobs))
