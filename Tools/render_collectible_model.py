# Offline artwork pipeline. Blender Python needs NumPy and Pillow.
# Usage: blender -b -t 4 -P Tools/render_collectible_model.py -- model.glb end_crystal 6 12 TMessagesProj/src/main
import bpy, math, sys, numpy as np
from mathutils import Vector
from PIL import Image
from pathlib import Path
src, name, duration, elev, out = sys.argv[sys.argv.index('--')+1:]
duration=float(duration); elev=float(elev)
out=Path(out); res=out/'res/drawable-nodpi'; assets=out/'assets/seals'; res.mkdir(parents=True,exist_ok=True); assets.mkdir(parents=True,exist_ok=True)
bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=src)
s=bpy.context.scene
s.render.fps=24
end=round(duration*24)
def bounds():
 d=bpy.context.evaluated_depsgraph_get(); pts=[]
 for obj in s.objects:
  if obj.type=='MESH':
   o=obj.evaluated_get(d); pts.extend(o.matrix_world @ Vector(v) for v in o.bound_box)
 return np.array(pts)
corners=[]
for frame in range(1,end+1,max(1,end//8)):
 s.frame_set(frame); corners.extend(bounds())
corners=np.array(corners); center=Vector((corners.min(0)+corners.max(0))/2); radius=max(np.linalg.norm(corners-np.array(center),axis=1)); print('BOUNDS',center,radius,flush=True)
s.render.engine='CYCLES'; s.cycles.samples=10; s.cycles.use_denoising=False
s.render.film_transparent=True; s.render.image_settings.file_format='PNG'; s.render.image_settings.color_mode='RGBA'; s.render.resolution_percentage=100
s.world.color=(.15,.15,.15)
bpy.ops.object.camera_add(); cam=bpy.context.object; s.camera=cam; cam.data.type='ORTHO'; cam.data.ortho_scale=radius*2.15
cam.data.clip_start=max(.00001,radius*.001); cam.data.clip_end=radius*100
for pos,power,size in [((1,-3,3),500,3),((-3,-1,1),250,2),((1,3,2),400,2)]:
 bpy.ops.object.light_add(type='AREA',location=center+Vector(pos)*radius); o=bpy.context.object; o.data.energy=power*radius**2; o.data.shape='DISK'; o.data.size=size*radius; o.rotation_euler=(center-o.location).to_track_quat('-Z','Y').to_euler()
def render(frame,yaw,px,path):
 s.frame_set(frame); a=math.radians(yaw); b=math.radians(elev)
 cam.location=center+Vector((math.sin(a)*math.cos(b),-math.cos(a)*math.cos(b),math.sin(b)))*radius*5
 cam.rotation_euler=(center-cam.location).to_track_quat('-Z','Y').to_euler()
 s.render.resolution_x=s.render.resolution_y=px; s.render.filepath=str(path)
 bpy.ops.render.render(write_still=True)
s.cycles.samples=64
render(1,0,384,res/f'materialless_badge_{name}.png')
render(1,180,384,res/f'materialless_badge_{name}_back.png')
s.cycles.samples=12
tmp=Path('/tmp')/f'materialless_{name}_frame.png'
for mode, count in [('yaw', 24), ('loop', 48)]:
 atlas=Image.new('RGBA',(192*6,192*(count//6)))
 for i in range(count):
  render(1 if mode=='yaw' else 1+round(i*end/count),i*15 if mode=='yaw' else 0,192,tmp)
  atlas.paste(Image.open(tmp).convert('RGBA'),((i%6)*192,(i//6)*192))
 atlas.save(assets/f'{name}_{mode}.webp',quality=84,method=4)
