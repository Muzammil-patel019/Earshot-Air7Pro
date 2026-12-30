"""Blender 4.x. Run with blender -b -t 4 -P android/tools/render_orb.py."""
import bpy
from math import pi, sin, cos, sqrt
from mathutils import Vector
from pathlib import Path

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = 'CYCLES'
scene.cycles.samples = 20
scene.cycles.use_denoising = False
scene.render.film_transparent = True
scene.render.resolution_percentage = 100
scene.render.resolution_x = scene.render.resolution_y = 512
scene.render.image_settings.color_mode = 'RGBA'
scene.world = bpy.data.worlds.new('Studio')
scene.world.color = (.018,.036,.05)

def enamel(name, color, light):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n = m.node_tree.nodes.get('Principled BSDF')
    for key, value in {'Base Color': (*color,1), 'Metallic': .69, 'Roughness':.235,
                       'Coat Weight':.36, 'Emission Color':(*color,1), 'Emission Strength':light}.items():
        n.inputs[key].default_value = value
    return m

shell = enamel('Verdigris', (.018,.135,.107),.02)
edge = enamel('Sea glass', (.13,.48,.365),.06)
line = enamel('Signal', (.13,.94,.66),1.2)
# Curved lamellae follow a continuous wave over the spherical envelope.
for i in range(-17,18):
    verts, faces = [], []
    for j in range(144):
        a = j * 2*pi/144
        for side in (-1,1):
            z = (i + .414*side)/17.57
            r = sqrt(1-z*z)
            x,y = r*cos(a), r*sin(a)
            angle = .33*sin(2.7*x+.55)
            verts.append((x,y*cos(angle)-z*sin(angle),z*cos(angle)+y*sin(angle)))
    for j in range(0,288,2):
        faces.append((j,(j+2)%288,(j+3)%288,j+1))
    faces.extend([tuple(range(286,-1,-2)),tuple(range(1,288,2))])
    mesh = bpy.data.meshes.new('Shell')
    mesh.from_pydata(verts,[],faces)
    obj = bpy.data.objects.new('Wave %d'%i,mesh)
    scene.collection.objects.link(obj)
    obj.rotation_euler[1] = -.42
    mesh.materials.append(line if i==0 else edge if abs(i)==1 else shell)
    for face in mesh.polygons: face.use_smooth = face.index<144
    bevel = obj.modifiers.new('Rolled rim','BEVEL')
    bevel.width = .017
    bevel.segments = 4
    bevel.harden_normals = True

def aim(obj,xyz):
    obj.location = xyz
    obj.rotation_euler = (-Vector(xyz)).to_track_quat('-Z','Y').to_euler()

for xyz, rgb, power, size, height in [
    ((-3,-3,4),(.82,1,.94),560,4,2.3),
    ((3,1,2),(.44,1,.83),690,1.4,4),
    ((-2,.7,-2),(.24,.65,1),335,2,1),
    ((2,-4,-1),(.5,.82,.91),110,1,3)]:
    bpy.ops.object.light_add(type='AREA')
    lamp = bpy.context.object
    aim(lamp,xyz)
    lamp.data.shape = 'RECTANGLE'
    lamp.data.size, lamp.data.size_y = size,height
    lamp.data.color, lamp.data.energy = rgb,power
bpy.ops.object.camera_add()
scene.camera = bpy.context.object
aim(scene.camera,(0,-7,.42))
scene.camera.data.type = 'ORTHO'
scene.camera.data.ortho_scale = 2.18
scene.render.filepath = str(Path(__file__).resolve().parents[1]/'app/src/main/assets/web/orb.png')
bpy.ops.wm.save_as_mainfile(filepath='/tmp/Earshot-orb.blend')
bpy.ops.render.render(write_still=True)
