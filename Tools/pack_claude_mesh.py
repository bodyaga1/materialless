"""Pack the supplied GLB's unchanged mesh, UVs and PBR values for Android GLES.
No geometry is simplified and no material colors are rewritten.
"""
import json, struct, hashlib, sys
from pathlib import Path
import numpy as np

def pack(source, output):
    raw=Path(source).read_bytes()
    assert hashlib.sha256(raw).hexdigest()=="b22ab34495f39daad7167133247fb8d29d640db8a797950cb3f2f4cfa33acaa3"
    magic,version,total=struct.unpack_from("<4sII",raw)
    assert (magic,version,total)==(b"glTF",2,len(raw))
    size,kind=struct.unpack_from("<I4s",raw,12);assert kind==b"JSON"
    doc=json.loads(raw[20:20+size])
    length,kind=struct.unpack_from("<I4s",raw,20+size);assert kind==b"BIN\0"
    binary=raw[28+size:28+size+length]
    def view(index):
        v=doc['bufferViews'][index]
        p=v.get('byteOffset',0)
        return binary[p:p+v['byteLength']]
    def accessor(index):
        a=doc['accessors'][index]; assert not a.get('sparse')
        v=doc['bufferViews'][a['bufferView']]; assert not v.get('byteStride')
        dtype={5126:'<f4',5123:'<u2'}[a['componentType']]
        n={'VEC3':3,'VEC2':2,'SCALAR':1}[a['type']]
        return np.frombuffer(view(a['bufferView']),dtype=dtype,count=n*a['count'],offset=a.get('byteOffset',0)).reshape(-1,n)
    groups=[([],[],0) for _ in doc['materials']]
    positions=[]
    def visit(index,parent):
        n=doc['nodes'][index]; assert 'matrix' not in n and 'scale' not in n
        mat=np.eye(4)
        x,y,z,w=n.get('rotation',[0,0,0,1])
        mat[:3,:3]=[[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],
                     [2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],
                     [2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]]
        mat[:3,3]=n.get('translation',[0,0,0])
        mat=parent@mat
        for c in n.get('children',[]):visit(c,mat)
        if 'mesh' not in n:return
        for p in doc['meshes'][n['mesh']]['primitives']:
            assert p.get('mode',4)==4
            a=p['attributes']
            pos=accessor(a['POSITION'])@mat[:3,:3].T+mat[:3,3]
            normal=accessor(a['NORMAL'])@mat[:3,:3].T
            uv=accessor(a['TEXCOORD_0']) if 'TEXCOORD_0' in a else np.zeros((len(pos),2))
            vertices,indices,count=groups[p['material']]
            positions.append(pos)
            vertices.append(np.concatenate([pos,normal,uv],axis=1))
            ids=accessor(p['indices']).ravel().astype(np.uint32)+count
            assert np.max(ids)<65536
            indices.append(ids.astype('<u2'))
            groups[p['material']]=(vertices,indices,count+len(pos))
    for root in doc['scenes'][doc['scene']]['nodes']:visit(root,np.eye(4))
    vs=np.concatenate(positions)
    center=(vs.min(axis=0)+vs.max(axis=0))*.5
    radius=np.linalg.norm(vs-center,axis=1).max()
    # Match the original orthographic asset presentation with margin for every view.
    scale=1/(radius*1.04)
    tex=doc['images'][doc['textures'][0]['source']]
    assert tex['mimeType']=='image/png'
    texture=view(tex['bufferView'])
    data=bytearray(struct.pack('<4sII',b'CLO2',len(groups),len(texture)))
    data.extend(texture)
    for (verts,indices,count),m in zip(groups,doc['materials']):
        arr=np.concatenate(verts);arr[:,:3]=(arr[:,:3]-center)*scale
        idx=np.concatenate(indices)
        p=m['pbrMetallicRoughness']; coat=m.get('extensions',{}).get('KHR_materials_clearcoat',{})
        color=p.get('baseColorFactor',[1,1,1,1])
        values=[*color,p.get('metallicFactor',1),p.get('roughnessFactor',1),
                coat.get('clearcoatFactor',0),coat.get('clearcoatRoughnessFactor',.15)]
        flags=(1 if 'baseColorTexture' in p else 0)|(2 if m.get('alphaMode')=='BLEND' else 0)
        data.extend(struct.pack('<III8f',len(arr),len(idx),flags,*values))
        data.extend(arr.astype('<f4').tobytes());data.extend(idx.astype('<u2').tobytes())
    Path(output).write_bytes(data)
    print(f'{len(groups)} material groups, {sum(c for a,b,c in groups)} vertices, {sum(len(i) for a,b,c in groups for i in b)//3} triangles; {len(data)} bytes')

if __name__=='__main__':pack(*sys.argv[1:])
