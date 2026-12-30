'''Render the supplied GLB without changing its meshes or materials.
Usage: blender -b -P Tools/render_claude_orange.py -- <GLB> <existing output dir>
'''
import bpy, math, sys, os
from mathutils import Vector
from math import sin, cos, radians
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=os.path.abspath(sys.argv[sys.argv.index('--')+1]))
s=bpy.context.scene
vs=[o.matrix_world @ Vector(c) for o in s.objects if o.type=='MESH' for c in o.bound_box]
lo=Vector(tuple(min(v[i] for v in vs) for i in range(3))); hi=Vector(tuple(max(v[i] for v in vs) for i in range(3)))
center=(lo+hi)*.5; radius=max((v-center).length for v in vs)
print('BOUNDS',lo,hi,center,radius,flush=True)
camera=bpy.data.cameras.new('Render camera'); cam=bpy.data.objects.new('Render camera',camera); s.collection.objects.link(cam); s.camera=cam; camera.type='ORTHO'; camera.ortho_scale=2*radius*1.04
def point(o,target): o.rotation_euler=(target-o.location).to_track_quat('-Z','Y').to_euler()
for name,loc,power,size in [('Key',(-4,-6,9),1800,5),('Fill',(5,-4,5),1050,5),('Rim',(1,5,7),1600,4)]:
 d=bpy.data.lights.new(name,'AREA');d.energy=power;d.shape='DISK';d.size=size;o=bpy.data.objects.new(name,d);s.collection.objects.link(o);o.location=center+Vector(loc);point(o,center)
s.world=bpy.data.worlds.new('Studio');s.world.use_nodes=True;s.world.node_tree.nodes['Background'].inputs[0].default_value=(.24,.24,.24,1);s.world.node_tree.nodes['Background'].inputs[1].default_value=.5
s.render.engine='CYCLES';s.cycles.samples=24;s.cycles.use_denoising=False;s.render.film_transparent=True
s.render.resolution_x=s.render.resolution_y=256;s.render.resolution_percentage=100;s.render.image_settings.file_format='PNG';s.render.image_settings.color_mode='RGBA';s.render.threads_mode='FIXED';s.render.threads=6
s.view_settings.view_transform='AgX'
def render(yaw,pitch,res,filename):
 a,b=radians(yaw),radians(pitch)
 cam.location=center+Vector((sin(a)*cos(b),-cos(a)*cos(b),sin(b)))*radius*4
 point(cam,center);s.render.resolution_x=s.render.resolution_y=res;s.render.filepath=filename;bpy.ops.render.render(write_still=True)
out=sys.argv[sys.argv.index('--')+2]
for pitch in (0,-25,25):
 for idx in range(72):
  path=os.path.join(out,f'{pitch}_{idx:02d}.png')
  if not os.path.exists(path): render(idx*5,pitch,224,path)
s.cycles.samples=96
render(0,0,512,os.path.join(out,'front.png'))
render(180,0,512,os.path.join(out,'back.png'))
