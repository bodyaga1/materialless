#!/usr/bin/env python3
"""Original Silver, Gold and Diamond materialless seals, preserving the native cookie silhouette.

Uses the alpha/plane from materialless's existing owned artwork, but rebuilds the
front and rear relief, glazing, metal and gemstone facets from analytic surfaces.
No serial or text is baked into the textures (SupporterSealView engraves it).
"""
from pathlib import Path
import math
import re
import argparse

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"
GEOMETRY = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges/SupporterSealGeometry.java"
SIZE = 512
N = SIZE * 2
Y, X = np.mgrid[:N, :N].astype(np.float32)
X, Y = (X+.5)/N*2-1, (Y+.5)/N*2-1
R = np.hypot(X, Y)
A = np.mod(np.arctan2(Y, X), 2*np.pi)
EDGE = 2/N
COORD = np.clip((X*.36 + Y*.64 + 1)*.5, 0, 1)
DIRECTION = np.cos(A + 2.2)
SOURCE = Image.open(OUT / "materialless_supporter_seal.png").convert("RGBA")
SOURCE_BACK = Image.open(OUT / "materialless_supporter_seal_back.png").convert("RGBA")
assert SOURCE.size == SOURCE_BACK.size == (SIZE, SIZE)

# Exact production radial projection coordinates, not a second approximate cookie mesh.
def outline_points():
    text = GEOMETRY.read_text().split("static final float[] OUTLINE = {", 1)[1].split("};", 1)[0]
    return np.array([float(v) for v in re.findall(r"(-?\d+\.\d+)f", text)]).reshape(-1, 2)

def radial_outline():
    points = outline_points()
    angles = np.mod(np.arctan2(points[:, 1], points[:, 0]), 2*np.pi)
    order = np.argsort(angles)
    return np.interp(A, angles[order], np.hypot(*points.T)[order], period=2*np.pi)

F = R / radial_outline()

def rgba(rgb):
    return Image.fromarray(np.uint8(np.clip(rgb, 0, 255)), "RGB").convert("RGBA")

def gradient(stops, coord):
    return np.stack([np.interp(coord, [p for p, _ in stops], [c[i] for _, c in stops])
                     for i in range(3)], axis=-1)

def sheen(stops):
    return gradient(stops, COORD)

def color(c):
    return np.broadcast_to(np.array(c, dtype=np.float32), (N, N, 3))

def mask_inside(distance, limit):
    t = np.clip((limit - distance) / EDGE + .5, 0, 1)
    return t*t*(3-2*t)

def overlay(dst, rgb, alpha):
    return np.asarray(dst) * (1-alpha[..., None]) + np.asarray(rgb) * alpha[..., None]

def fill(dst, distance, limit, rgb):
    return overlay(dst, rgb, mask_inside(distance, limit))

def edge_highlight(rgb, distance, limit, width, gain):
    # A thin material lip catches the fixed upper-left key; the opposite edge
    # remains shaded. It reads as a cut/metallic bevel, not a neon halo.
    edge = np.exp(-((distance-limit)/width)**2)
    reflection = np.clip(DIRECTION*.85 + .25, -.45, 1.)
    return rgb + (edge*reflection*gain)[..., None]

def soft_shadow(distance, radius, width=.025):
    return np.exp(-((distance-radius)/width)**2)

def petal_outline():
    # The original branded flower appears on the unnumbered back. Invert its
    # mirror to match the front; isolate its warm dark silhouette.
    back = np.asarray(SOURCE_BACK.transpose(Image.Transpose.FLIP_LEFT_RIGHT).resize((N,N), Image.Resampling.BICUBIC)).astype(float)
    petal = np.clip((148-back[..., 0]) / 72, 0, 1) * (R < .64)
    return petal

PETAL = petal_outline()
source = np.asarray(SOURCE.resize((N,N), Image.Resampling.BICUBIC)).astype(float)
# The native Telegram plane uses ivory shades within the flower. Lift that
# silhouette and the original folded facets, but shade in each new material.
PLANE = np.clip((source[...,0]-95)/55,0,1)*PETAL
PLANE_KEY = np.clip((source[...,0] - 171)/82, 0, 1)
# Facet cuts extend the medallion with wide flat planes, not micro-facets.
SECTOR = np.floor(np.mod(A+np.pi/8,2*np.pi)/(np.pi/4)).astype(int)
FACET = np.cos((SECTOR.astype(float)*np.pi/4)+2.35)
# alternating diagonals give a distinct cut around the inner crown
CUT = np.where(np.sin(A*4) > 0, .45, -.25)
# Each eightfold crown sector is split along a long diagonal connecting the
# central face to its outer point. The adjoining flat planes catch different
# amounts of cool light; these are large enough to retain their cut at 24dp.
LOCAL = np.mod(A+np.pi/8,np.pi/4)/(np.pi/4)
CROWN_DIAGONAL = LOCAL - np.clip((R-.50)/.48,.10,.90)
CROWN_CUT = np.where(CROWN_DIAGONAL >= 0, 1., -1.)
SEAM = np.exp(-(CROWN_DIAGONAL/.012)**2)

def make(tier, rear):
    diamond = tier == "diamond"
    if diamond:
        lip = sheen([(0,(116,181,209)),(.20,(230,248,255)),(.40,(168,211,228)),
                     (.57,(98,151,179)),(.72,(213,237,248)),(1,(89,131,160))])
        base = sheen([(0,(72,128,165)),(.35,(132,195,220)),(.64,(53,112,151)),(1,(34,72,108))])
        metal = sheen([(0,(214,245,255)),(.26,(138,188,213)),(.50,(235,250,255)),
                      (.71,(83,146,181)),(1,(165,206,227))])
        glaze = sheen([(0,(165,224,246)),(.35,(116,192,226)),(.66,(70,144,193)),(1,(71,122,169))])
        glaze += ((FACET*34 + CROWN_CUT*24 + SEAM*12) * (R>.62))[...,None] * np.array([1.13,1.0,.76])
        groove = sheen([(0,(99,156,186)),(.5,(63,105,143)),(1,(40,81,120))])
        medallion = sheen([(0,(219,250,255)),(.27,(180,222,243)),(.63,(121,190,224)),(1,(95,152,195))])
        medallion += ((FACET*23 + CROWN_CUT*17 + SEAM*10) * np.clip((R-.39)/.14,0,1))[...,None] * np.array([1.1,1.0,.8])
        jewel = sheen([(0,(75,137,183)),(.30,(55,111,170)),(.65,(39,83,139)),(1,(21,60,106))])
        jewel += ((FACET*18+18*CUT) * np.clip(R/.52,.2,1.))[...,None] * np.array([1.1,1.0,.85])
        plate = sheen([(0,(193,231,247)),(.5,(146,198,226)),(1,(113,165,203))])
        plane = gradient([(0,(128,185,217)),(.42,(189,227,246)),(1,(248,253,255))],PLANE_KEY)
        inner_glint = (230,250,255)
    elif tier == "silver":
        # Cool-neutral sterling, subtly satin-brushed rather than a blue gemstone.
        # Wide silver reflections on the lip keep it distinct from matte grey.
        lip = sheen([(0,(171,174,181)),(.20,(250,250,252)),(.38,(164,168,174)),
                     (.57,(229,232,236)),(.75,(135,139,145)),(1,(98,100,106))])
        base = sheen([(0,(91,94,100)),(.34,(148,151,157)),(.67,(86,89,95)),(1,(63,65,70))])
        metal = sheen([(0,(246,248,250)),(.23,(168,171,177)),(.44,(255,255,255)),
                       (.64,(139,143,150)),(.80,(221,224,229)),(1,(111,113,120))])
        glaze = sheen([(0,(227,230,234)),(.33,(201,205,211)),(.55,(177,181,187)),
                       (.77,(206,208,212)),(1,(145,149,154))])
        groove = sheen([(0,(150,154,161)),(.5,(99,103,109)),(1,(81,84,89))])
        medallion = sheen([(0,(248,249,250)),(.35,(228,231,235)),(.68,(193,197,203)),(1,(172,177,185))])
        jewel = sheen([(0,(78,81,88)),(.4,(58,61,67)),(.7,(47,50,56)),(1,(33,35,39))])
        plate = sheen([(0,(211,214,220)),(.45,(189,193,201)),(1,(162,167,174))])
        plane = gradient([(0,(139,144,153)),(.42,(199,205,212)),(1,(253,254,255))],PLANE_KEY)
        inner_glint = (249,251,253)
    else:
        lip = sheen([(0,(221,170,70)),(.22,(255,233,163)),(.43,(180,117,43)),
                     (.63,(238,190,75)),(.82,(154,96,26)),(1,(123,73,25))])
        base = sheen([(0,(141,83,28)),(.32,(192,126,37)),(.65,(128,72,24)),(1,(92,51,19))])
        metal = sheen([(0,(255,239,178)),(.25,(188,128,38)),(.45,(249,217,129)),
                      (.63,(177,108,30)),(.81,(236,187,78)),(1,(141,85,24))])
        glaze = sheen([(0,(244,207,126)),(.35,(231,178,75)),(.66,(192,128,38)),(1,(168,103,30))])
        groove = sheen([(0,(174,115,40)),(.5,(117,66,21)),(1,(91,47,15))])
        medallion = sheen([(0,(255,238,172)),(.38,(250,220,140)),(.67,(211,163,75)),(1,(205,145,50))])
        jewel = sheen([(0,(120,72,29)),(.35,(89,48,18)),(.66,(76,36,13)),(1,(53,25,11))])
        plate = sheen([(0,(236,194,105)),(.44,(218,162,63)),(1,(184,116,31))])
        plane = gradient([(0,(178,113,35)),(.42,(231,184,78)),(1,(255,243,181))], PLANE_KEY)
        inner_glint = (255,240,172)

    # Rebuild the seal's layered outer flange from its own contour. Very few,
    # generous faces and restrained detail make the icon clear at chat size.
    im = np.array(base, copy=True)
    im = fill(im, F, .989, lip)
    im = fill(im, F, .961, groove)
    im = fill(im, F, .935, metal)
    im = fill(im, F, .889, groove)
    im = fill(im, F, .863, glaze)
    im = edge_highlight(im,F,.865,.010,27)
    # A circular die under the raised seal center.
    im -= (soft_shadow(R,.685,.038)*15)[...,None]
    im = fill(im,R,.674,groove)
    im = fill(im,R,.658,metal)
    im = fill(im,R,.630,medallion)
    im = edge_highlight(im,R,.628,.008,26)

    if rear:
        # Blank recessed plate. Dynamic number has deliberately roomy center;
        # no plane, no status text and no tier name is baked in.
        im = fill(im,R,.498,groove)
        im = fill(im,R,.484,metal)
        im = fill(im,R,.466,plate)
        im = edge_highlight(im,R,.468,.011,-10)
        # Keep the back quiet. Four soft reflected planes reside outside the
        # numeral field, preserving readability down to the smallest serial.
        if diamond:
            back_facet = (FACET*7 + CUT*5) * np.clip((R-.47)/.10,0,1) * (R<.63)
            im += back_facet[...,None]
    else:
        # The trademark flower/plane stays instantly recognizable at tiny
        # sizes, with its own deep enamel relief rather than an extra symbol.
        im = overlay(im, jewel, PETAL)
        # Small bevel inside the flower. Roll the source mask to find the
        # inside wall, never make an exterior broad drop-shadow.
        shift = 3
        bevel = PETAL * np.clip(PETAL - np.roll(PETAL, (shift,shift),axis=(0,1)),0,1)
        im = overlay(im, color(inner_glint), bevel*.50)
        # Directional plane highlight is independently mapped from the
        # original fold faces. The pale top and darker underneath fold are
        # distinct even as a 24dp status glyph.
        shadow_plane = np.roll(PLANE,(3,1),axis=(0,1)) * PETAL
        im = overlay(im, jewel*.58, shadow_plane*.85)
        im = overlay(im, plane, PLANE)
        cut = PLANE * np.clip(PLANE - np.roll(PLANE, (2,1),axis=(0,1)),0,1)
        im = overlay(im, color(inner_glint), cut*.88)

    # The geometry already uses the source seal's asymmetric edge samples.
    # Mirror the rear color field and restore the exact original AA alpha.
    image = rgba(im).resize((SIZE,SIZE), Image.Resampling.LANCZOS)
    if rear:
        image = image.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
        image.putalpha(SOURCE_BACK.getchannel("A"))
    else:
        image.putalpha(SOURCE.getchannel("A"))
    return image

def model_render(tier, faces, yaw, pitch, size=384, label="#0000"):
    """Host preview of the same perspective projection, contour and four mesh
    rings used by SupporterSealView/GuitarEdgeGeometry (not an Android capture).
    Render depth-sorted side quads and one homography-projected native texture.
    """
    factor = 2
    n = size * factor
    extent = n*.37
    sy, cy = math.sin(math.radians(yaw)), math.cos(math.radians(yaw))
    sx, cx = math.sin(math.radians(pitch)), math.cos(math.radians(pitch))
    outline = outline_points()
    tangent = np.roll(outline,-1,axis=0)-np.roll(outline,1,axis=0)
    local = np.stack((tangent[:,1],-tangent[:,0]),axis=-1)
    local /= np.linalg.norm(local,axis=-1,keepdims=True)
    normals = .6*local+.2*(np.roll(local,1,axis=0)+np.roll(local,-1,axis=0))
    normals /= np.linalg.norm(normals,axis=-1,keepdims=True)
    def rotate(x,y,z):
        tx, tz = cy*x+sy*z,-sy*x+cy*z
        return tx, cx*y-sx*tz, sx*y+cx*tz
    def project(x,y,z):
        xx,yy,zz = rotate(x,y,z)
        perspective = 4.5/(4.5-zz)
        return np.stack((n*.5+xx*perspective*extent,n*.5+yy*perspective*extent,zz),axis=-1)
    def light(x,y,z):
        tx,ty,tz = rotate(x,y,z)
        return .28+.61*np.maximum(0,-.40*tx-.52*ty+.755*tz)+.11*np.maximum(0,.82*tx+.3*ty+.486*tz)
    def specular(x,y,z,exp):
        tx,ty,tz = rotate(x,y,z)
        return np.maximum(0,-.214*tx-.278*ty+.936*tz)**exp
    rings=[]
    vertex_colors=[]
    edge_lip,edge_wall = {
        "silver": ((221,225,230),(135,139,146)), "gold": ((230,186,99),(169,105,35)),
        "diamond": ((199,234,246),(89,150,186))
    }[tier]
    for k,z in enumerate((.092,.076,-.076,-.092)):
        points = outline+normals*(0 if k in (0,3) else .005)
        rings.append(project(points[:,0],points[:,1],np.full(len(outline),z)))
        nz=[.78,.18,-.18,-.78][k]
        nx,ny = normals.T*math.sqrt(1-nz*nz)
        l=np.minimum(1,light(nx,ny,nz)+.06*specular(nx,ny,nz,22))
        base=np.array(edge_lip if k in (0,3) else edge_wall)
        vertex_colors.append(np.clip(base[None,:]*(.60+l[:,None]*.70) + l[:,None]**2*np.array((13,7,3)),0,255))
    visible=[]
    for k in range(3):
        a,b=rings[k],rings[k+1]
        for i in range(len(outline)):
            j=(i+1)%len(outline)
            x=a[j]-a[i]
            y=b[i]-a[i]
            if y[0]*x[1]-y[1]*x[0]<=0: continue
            points=np.array([a[i],b[i],b[j],a[j]])
            colors=np.array([vertex_colors[k][i],vertex_colors[k+1][i],vertex_colors[k+1][j],vertex_colors[k][j]])
            visible.append((points[:,2].mean(),points[:,:2],tuple(np.uint8(colors.mean(axis=0)))))
    im=Image.new("RGBA",(n,n))
    draw=ImageDraw.Draw(im)
    for _,points,col in sorted(visible,key=lambda k:k[0]):
        draw.polygon([tuple(pt) for pt in points],fill=col+(255,))
    front=cy*cx>0
    if abs(cy*cx)>.003:
        face=faces[0 if front else 1].copy()
        if not front and label:
            # Preview uses the same inset-path geometry, approximating Android
            # DEFAULT_BOLD with the local Sans font; the exported asset is blank.
            mask=Image.new("L",(SIZE,SIZE))
            layer=ImageDraw.Draw(mask)
            font_path="/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
            font=ImageFont.truetype(font_path,round(SIZE*.115))
            width=layer.textlength(label,font=font)
            if width>SIZE*.41: font=ImageFont.truetype(font_path,round(font.size*SIZE*.41/width))
            box=layer.textbbox((0,0),label,font=font)
            layer.text((SIZE/2-(box[0]+box[2])/2,SIZE/2-(box[1]+box[3])/2),label,font=font,fill=255)
            opening=np.array(mask,dtype=float)/255
            bevel=max(1,round(font.size*.047))
            shadow=np.clip(opening-np.roll(opening,(bevel,bevel),axis=(0,1)),0,1)
            highlight=np.clip(opening-np.roll(opening,(-bevel,-bevel),axis=(0,1)),0,1)
            floor,s,h = {
                "silver": ((85,90,100),(43,46,53),(243,245,248)),
                "gold": ((129,80,23),(73,39,8),(244,206,129)),
                "diamond": ((49,95,131),(21,55,90),(216,246,255))
            }[tier]
            arr=np.array(face,dtype=float)
            rgb=overlay(arr[:,:,:3],np.array(floor),opening)
            rgb=overlay(rgb,np.array(s),shadow)
            rgb=overlay(rgb,np.array(h),highlight)
            arr[:,:,:3]=rgb
            face=Image.fromarray(np.uint8(arr),"RGBA")
        l=light(0.,0.,1. if front else -1.)
        s=specular(0.,0.,1. if front else -1., {"silver":24,"diamond":32,"gold":18}[tier])
        strength=round(32*(.76*l+.24*s))/32
        mul=round(206+44*strength)
        highlight=strength**2
        multiply=np.array({"diamond":[mul-4,mul,mul+5],"gold":[mul+3,mul,mul-3],"silver":[mul,mul,mul+1]}[tier])
        add=highlight*np.array({"diamond":[24,30,36],"gold":[31,25,14],"silver":[29,30,32]}[tier])
        arr=np.array(face,dtype=float);arr[:,:,:3]=arr[:,:,:3]*multiply/255+add
        face=Image.fromarray(np.uint8(np.clip(arr,0,255)),"RGBA")
        direction=1 if front else -1
        z=.092 if front else -.092
        corners=project(np.array([-direction,direction,direction,-direction]),np.array([-1,-1,1,1]),np.full(4,z))[:,:2]
        texture=np.array([(0,0),(SIZE,0),(SIZE,SIZE),(0,SIZE)],dtype=float)
        mat=[]; rhs=[]
        for (u,v),(x,y) in zip(corners,texture):
            mat.extend(([u,v,1,0,0,0,-u*x,-v*x],[0,0,0,u,v,1,-u*y,-v*y]))
            rhs.extend((x,y))
        perspective=np.linalg.solve(np.array(mat),np.array(rhs))
        warped=face.transform((n,n),Image.Transform.PERSPECTIVE,tuple(perspective),Image.Resampling.BICUBIC)
        im.alpha_composite(warped)
    return im.resize((size,size),Image.Resampling.LANCZOS)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--preview", type=Path)
    args = parser.parse_args()
    rendered = []
    for tier in ("silver","gold","diamond"):
        row=[]
        for rear in (False,True):
            image=make(tier,rear)
            image.save(OUT / f"materialless_badge_supporter_{tier}{'_back' if rear else ''}.png", optimize=True)
            row.append(image)
        rendered.append(row)
    if args.preview:
        # A host-rendered model sheet from the actual assets and mesh; no
        # fabricated UI or fake device screenshot.
        preview=Image.new("RGB",(1370,1245),(19,20,24))
        draw=ImageDraw.Draw(preview)
        font=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",25)
        small=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",16)
        caption=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",12)
        for row,tier in enumerate(("silver","gold","diamond")):
            y=row*405+12
            draw.text((24,y+18),tier.upper(),font=font,fill="#e1e3e7")
            mini=rendered[row][0].resize((40,40),Image.Resampling.LANCZOS)
            preview.paste(mini,(45,y+78),mini)
            draw.text((24,y+134),"40px",font=small,fill="#aeb4c2")
            for j,(yaw,pitch,title) in enumerate(((0,0,"FRONT"),(-42,13,"¾ / THIN EDGE"),(180,0,"BACK / #0000"))):
                x=170+j*390
                draw.rounded_rectangle((x,y,x+378,y+388),26,fill="#24262c")
                asset=model_render(tier,rendered[row],yaw,pitch,378)
                preview.paste(asset,(x,y-3),asset)
                draw.text((x+189,y+365),title,font=small,anchor="mm",fill="#e1e3e7")
        draw.text((24,1227),"Materialless • texture/mesh preview • serial rendered separately from texture",font=caption,fill="#9a9eaa")
        args.preview.parent.mkdir(parents=True,exist_ok=True)
        preview.save(args.preview)

if __name__ == "__main__":
    main()
