"""Verify lossless packed geometry and the native large-view lifecycle."""
from pathlib import Path
import struct
import hashlib
import json
import numpy as np

ROOT=Path(__file__).resolve().parents[1]
MAIN=ROOT/"TMessagesProj/src/main"
ASSET=MAIN/"assets/seals"
BADGE=MAIN/"java/app/exteraless/badges"

def test_pack_preserves_all_original_triangles_texture_materials():
    original=(ASSET/"Claude-Orange.glb").read_bytes()
    assert hashlib.sha256(original).hexdigest()=="b22ab34495f39daad7167133247fb8d29d640db8a797950cb3f2f4cfa33acaa3"
    jslen=struct.unpack_from("<I",original,12)[0]
    doc=json.loads(original[20:20+jslen])
    texture_view=doc["bufferViews"][doc["images"][doc["textures"][0]["source"]]["bufferView"]]
    start=28+jslen+texture_view.get("byteOffset",0)
    packed=(ASSET/"claude_orange.mesh").read_bytes()
    magic,count,texlen=struct.unpack_from("<4sII",packed)
    assert magic==b"CLO2" and count==len(doc["materials"])
    assert packed[12:12+texlen]==original[start:start+texture_view["byteLength"]]
    pos=12+texlen
    ntri=0
    for m in doc["materials"]:
        vertices,indices,flags,*factors=struct.unpack_from("<III8f",packed,pos);pos+=44
        p=m["pbrMetallicRoughness"];c=m.get("extensions",{}).get("KHR_materials_clearcoat",{})
        assert np.allclose(factors, [*p.get("baseColorFactor",[1]*4),p.get("metallicFactor",1),p.get("roughnessFactor",1),c.get("clearcoatFactor",0),c.get("clearcoatRoughnessFactor",.15)])
        assert flags==int("baseColorTexture" in p)+2*int(m.get("alphaMode")=="BLEND")
        v=np.frombuffer(packed,dtype="<f4",count=vertices*8,offset=pos).reshape(-1,8)
        pos+=vertices*32
        assert np.isfinite(v).all() and (np.linalg.norm(v[:,:3],axis=1)<1).all()
        assert np.allclose(np.linalg.norm(v[:,3:6],axis=1),1,atol=.002)
        i=np.frombuffer(packed,dtype="<u2",count=indices,offset=pos);pos+=indices*2
        assert indices%3==0 and i.max()<vertices;ntri+=indices//3
    assert pos==len(packed) and ntri==41292

def test_full_size_renderer_has_continuous_angles_depth_and_no_readback():
    gpu=(BADGE/"ClaudeOrangeGpu.java").read_text()
    view=(BADGE/"ClaudeOrangeModelView.java").read_text()
    assert "Matrix.rotateM(model,0,yaw" in gpu and "Matrix.rotateM(model,0,-pitch" in gpu
    assert "GL_DEPTH_BUFFER_BIT" in gpu and "GL_DEPTH_TEST" in gpu
    assert "GL_LINEAR_MIPMAP_LINEAR" in gpu and "glGenerateMipmap" in gpu
    assert "glReadPixels" not in gpu and "GLES30.glDrawElements" in gpu
    assert "glDepthMask(false)" in gpu and "GL_ONE_MINUS_SRC_ALPHA" in gpu
    assert "TextureView.SurfaceTextureListener" in view and "HandlerThread" in view
    assert "eglDestroySurface" in view and "eglDestroyContext" in view
    assert "return false;" in view and "isReady()" in view
