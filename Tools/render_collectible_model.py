# Offline transparent source rendering (Blender 4.3+, NumPy). No app runtime dependency.
# Usage: blender -b -t 4 -P Tools/render_collectible_model.py -- model.glb end_crystal 4 12 /tmp/model-renders
# For Golden Apple use its supplied EnchantedApple.blend (not the flattened GLB).
# Pack using Tools/pack_collectible_model.py and Intel OIDN CPU.
import bpy, math, sys, os, numpy as np
from mathutils import Vector, Quaternion
from pathlib import Path
src,name,duration,elev,out=sys.argv[sys.argv.index('--')+1:]
duration=float(duration); elev=float(elev); out=Path(out); out.mkdir(parents=True,exist_ok=True)
apple=name=='golden_apple'
if apple:
 bpy.ops.wm.open_mainfile(filepath=src)
else:
 bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete(use_global=False)
 bpy.ops.import_scene.gltf(filepath=src)
s=bpy.context.scene
s.render.fps=24
end=round(duration*24)
totem=name=='totem'
crystal=name=='end_crystal'
if apple:
 s.view_settings.view_transform='Standard'; s.view_settings.exposure=-.6
if totem:
 s.frame_set(1)
 root=bpy.data.objects['Totem float and turn']
 initialLoc=root.location.copy(); initialRot=root.rotation_quaternion.copy()
 root.animation_data_clear()
 root.rotation_mode='QUATERNION'
 s.view_settings.exposure=-.25
if crystal:
 floating=bpy.data.objects['crystal_7']
 ring=bpy.data.objects['trucmuche_qui_tourne_21']
 # Fixed pedestal, coordinated gentle vertical hover; no contact with support.
 def pose(frame):
  phase=math.tau*(frame-1)/end
  source=1+(frame-1)*144/end
  s.frame_set(int(source),subframe=source-int(source))
  height=1.49+.060*math.sin(phase)
  floating.location.z=height
  ring.location.z=height
  bpy.context.view_layer.update()

else:
 def pose(frame):
  s.frame_set(frame)
  if totem:
   phase=math.tau*(frame-1)/end
   root.location=initialLoc+Vector((0,0,.035*math.sin(phase)))
   root.rotation_quaternion=Quaternion((0,0,1),math.radians(8)*math.sin(phase)) @ initialRot
   bpy.context.view_layer.update()
def bounds():
 d=bpy.context.evaluated_depsgraph_get(); pts=[]
 for obj in s.objects:
  if obj.type=='MESH':
   o=obj.evaluated_get(d); pts.extend(o.matrix_world @ Vector(v) for v in o.bound_box)
 return np.array(pts)
corners=[]
for frame in range(1,end+1,max(1,end//8)):
 pose(frame); corners.extend(bounds())
corners=np.array(corners); center=Vector((corners.min(0)+corners.max(0))/2); radius=max(np.linalg.norm(corners-np.array(center),axis=1)); print('BOUNDS',center,radius,flush=True)
s.render.engine='CYCLES'; s.cycles.samples=10 if crystal else 6 if name=="skippy" else 12; s.cycles.use_denoising=False; s.cycles.max_bounces=5; s.cycles.diffuse_bounces=2; s.cycles.glossy_bounces=3; s.cycles.transmission_bounces=5
s.cycles.use_adaptive_sampling=True; s.cycles.adaptive_threshold=.09
s.render.film_transparent=True; s.render.image_settings.file_format='PNG'; s.render.image_settings.color_mode='RGBA'; s.render.resolution_percentage=100
if s.world is None: s.world=bpy.data.worlds.new("Studio")
s.world.color=(.15,.15,.15)
bpy.ops.object.camera_add(); cam=bpy.context.object; s.camera=cam; cam.data.type='ORTHO'; cam.data.ortho_scale=radius*2.15
cam.data.clip_start=max(.00001,radius*.001); cam.data.clip_end=radius*100
for pos,power,size in [((1,-3,3),500,3),((-3,-1,1),250,2),((1,3,2),400,2)]:
 bpy.ops.object.light_add(type='AREA',location=center+Vector(pos)*radius); o=bpy.context.object; o.data.energy=power*radius**2; o.data.shape='DISK'; o.data.size=size*radius; o.rotation_euler=(center-o.location).to_track_quat('-Z','Y').to_euler()
def render(frame,yaw,px,path,bob=0):
 pose(frame)
 a=math.radians(yaw+(24 if apple else 9 if totem else 0)); b=math.radians(elev)
 aim=center-Vector((0,0,bob))
 cam.location=aim+Vector((math.sin(a)*math.cos(b),-math.cos(a)*math.cos(b),math.sin(b)))*radius*5
 cam.rotation_euler=(aim-cam.location).to_track_quat('-Z','Y').to_euler()
 s.render.resolution_x=s.render.resolution_y=px; s.render.filepath=str(path)
 bpy.ops.render.render(write_still=True)
# 24 fps source prediction; never render the duplicate endpoint.
px=320
for i in range(end):
 path=out/f'{name}-loop-{i:03}.png'
 if not path.exists():
  render(1+i, i*360/end if apple else 0,px,path,.035*radius*math.sin(2*math.pi*i/end) if apple else 0)
for i in range(48):
 path=out/f'{name}-yaw-{i:03}.png'
 if not path.exists(): render(1,i*360/48,px,path)
