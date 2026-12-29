#!/usr/bin/env python3
"""Generate the original 2027 gingerbread collectible's two faces and mesh outline."""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy.ndimage import distance_transform_edt, gaussian_filter
import contourpy
from svgpathtools import parse_path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'TMessagesProj/src/main/res/drawable-nodpi'
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/badges/CollectibleTreeOutline.java'
SIZE, SS = 512, 3
N = SIZE * SS
y, x = np.indices((N,N), dtype=np.float32)
x /= SS
y /= SS

def path_mask(d):
    path = parse_path(d)
    img = Image.new("L", (N,N))
    pts = []
    for seg in path:
        count = max(3, int(math.ceil(seg.length(error=.01)*SS/2)))
        pts.extend((seg.point(t).real*SS,seg.point(t).imag*SS)
                   for t in np.linspace(0,1,count,endpoint=False))
    ImageDraw.Draw(img).polygon(pts, fill=255)
    return np.asarray(img) > 0

def rounded_star(cx,cy,r):
    pts = [(cx+math.sin(i*math.pi/5)*r*(1 if i%2==0 else .53),
            cy-math.cos(i*math.pi/5)*r*(1 if i%2==0 else .53)) for i in range(10)]
    p = []
    for i, cur in enumerate(pts):
        before, after = pts[i-1], pts[(i+1)%10]
        enter = tuple(c+(b-c)*.13 for c,b in zip(cur,before))
        leave = tuple(c+(a-c)*.13 for c,a in zip(cur,after))
        p += [('M' if i==0 else 'L')+f'{enter[0]},{enter[1]}',
              f'Q{cur[0]},{cur[1]} {leave[0]},{leave[1]}']
    return path_mask(' '.join(p)+' Z')

tree = path_mask("""
M256,77 Q267,77 278,93 L355,189 Q367,205 356,217
Q349,225 334,225 L324,225 L405,291 Q428,310 414,324
Q405,334 383,334 L373,334 L452,402 Q474,421 453,439
Q446,446 426,446 L306,446 L306,467 Q306,483 290,485
L222,485 Q206,483 206,467 L206,446 L86,446 Q66,446 54,437
Q39,421 60,402 L139,334 L129,334 Q107,334 98,324 Q84,310 107,291
L188,225 L178,225 Q163,225 156,217 Q145,205 157,189 L234,93 Q245,77 256,77 Z
""")
star = rounded_star(256,72,48)
outer = tree | star
# Distance-based lighting gives the baked rim genuine rounded height highlights.
def distance(mask):
    return distance_transform_edt(mask).astype(np.float32)/SS

def lerp_palette(t, stops):
    return np.stack([np.interp(t,[s[0] for s in stops],[s[1][k] for s in stops]) for k in range(3)], axis=-1).astype(np.float32)

def shade(mask, palette, vertical=(0,0), relief=7, grain=False):
    d = distance(mask)
    rgb=lerp_palette(d, palette)
    h = np.sqrt(np.clip(d/relief,0,1))
    dy,dx = np.gradient(gaussian_filter(h,2.1))
    light=np.clip((-dx-.8*dy)*SS*26,-.32,.37)
    rgb *= (1+light[...,None])
    v = vertical[0]+(vertical[1]-vertical[0])*(y/SIZE)
    rgb += v[...,None]
    if grain:
        rng=np.random.default_rng(77)
        tex=gaussian_filter(rng.normal(0,1,(N,N)).astype(np.float32),1)*2.1
        rgb += tex[...,None]
    return np.clip(rgb,0,255).astype(np.uint8),d

front_rgb, d = shade(outer,[(0,(109,49,19)),(2,(157,76,26)),(5,(194,107,39)),
                           (10,(230,157,63)),(15,(244,183,91)),(20,(202,111,40)),
                           (24,(215,129,49)),(35,(224,151,66))],vertical=(8,-10),relief=8,grain=True)

# Deliberately green frosting, leaving a continuous thick baked border and trunk.
icing = (distance(tree)>18)&(y<425)
icing_rgb, _ = shade(icing, [(0,(8,65,41)),(2,(6,108,56)),(5,(35,175,82)),
                             (9,(57,201,101)),(14,(9,143,69)),(27,(12,153,76)),
                             (45,(17,161,83))],vertical=(12,-8),relief=9)
# Broad, warm upper-left glaze reflection with a soft emerald falloff.
glaze = np.exp(-((x-201)/190)**2-((y-176)/235)**2)
icing_rgb = np.clip(icing_rgb.astype(np.float32) + glaze[...,None]*np.array([9,17,5]),0,255).astype(np.uint8)
front_rgb[icing]=icing_rgb[icing]

def image_from_rgb(rgb,mask=outer):
    return Image.fromarray(np.dstack((rgb,mask.astype(np.uint8)*255)),"RGBA")
front=image_from_rgb(front_rgb)
# Frosted tier curves: wide recolored golden icing rather than many tiny details.
def curve(d, color, width, offset_y=0):
    p=parse_path(d)
    pts=[]
    for seg in p:
        count=max(5,int(seg.length(error=.01)*SS/2))
        pts.extend((round(seg.point(t).real*SS),round((seg.point(t).imag+offset_y)*SS))
                   for t in np.linspace(0,1,count,endpoint=False))
    ImageDraw.Draw(front).line(pts,fill=color,width=round(width*SS),joint="curve")
    radius=width*SS/2
    dr=ImageDraw.Draw(front)
    for px,py in (pts[0],pts[-1]):
        dr.ellipse((px-radius,py-radius,px+radius,py+radius),fill=color)
for d in ["M202,185 Q256,216 310,185", "M148,290 Q255,337 363,290", "M107,403 Q253,456 405,403"]:
    curve(d,(10,89,43,255),10,3)
    curve(d,(249,192,60,255),7)
    curve(d,(255,236,163,255),2,-2)
# Keep all decorative paint strictly on icing so it cannot change the silhouette.
def ornament(cx,cy,r,col):
    # Offset dark ambient shadow; glossy candy highlight at upper-left.
    dr=ImageDraw.Draw(front)
    dr.ellipse(((cx-r)*SS,(cy-r+3)*SS,(cx+r)*SS,(cy+r+3)*SS),fill=(14,63,39,255))
    oy,ox=np.ogrid[:N,:N]
    dx=(ox/SS-cx)/r; dy=(oy/SS-cy)/r
    rad=dx*dx+dy*dy
    mask=rad<=1
    nz=np.sqrt(np.clip(1-rad,0,1))
    diffuse=np.clip(.51+.49*(-.48*dx-.55*dy+.68*nz),.37,1.0)
    broad=np.exp(-((dx+.32)**2+(dy+.34)**2)/.16)*.15
    sharp=np.exp(-((dx+.37)**2+(dy+.40)**2)/.028)*.35
    spec=broad+sharp
    # Coloured lacquer stays saturated beneath a compact white highlight.
    colors=np.stack([np.clip(diffuse*c+spec*(255-c*.42),0,255) for c in col],axis=-1).astype(np.uint8)
    arr=np.array(front)
    arr[mask,:3]=colors[mask]
    arr[mask,3]=255
    return Image.fromarray(arr,'RGBA')
for p in [(246,142,15,(246,47,58)),(216,236,16,(255,199,47)),(296,252,17,(242,80,153)),
          (173,355,18,(179,83,244)),(254,365,19,(255,156,46)),(334,354,18,(71,174,250))]:
    front=ornament(*p)
# Star embossed as gold candy, with the cookie silhouette remaining underneath.
gold=distance(star)>6
gold_rgb,_=shade(gold,[(0,(149,75,20)),(2,(220,144,31)),(5,(255,220,105)),
                       (8,(250,179,40)),(16,(255,209,64)),(25,(255,224,102))],
                  vertical=(9,-5),relief=7)
front_arr=np.array(front)
front_arr[gold,:3]=gold_rgb[gold]
front_arr[:,:,3]=outer.astype(np.uint8)*255
front=Image.fromarray(front_arr,'RGBA').resize((SIZE,SIZE),Image.Resampling.LANCZOS)
front.save(OUT/'materialless_badge_tree.png', optimize=True)
# Back: baked chocolate centre with a broad uninterrupted engraving surface.
back_rgb,_=shade(outer,[(0,(108,48,18)),(2,(148,69,26)),(5,(188,103,42)),
                        (10,(220,141,65)),(14,(174,91,40)),(21,(128,62,29)),
                        (25,(146,78,36)),(40,(121,55,26)),(54,(111,48,24))],
                 vertical=(8,-10),relief=8,grain=True)
back=image_from_rgb(back_rgb).resize((SIZE,SIZE),Image.Resampling.LANCZOS).transpose(Image.Transpose.FLIP_LEFT_RIGHT)
# Ensure the mirror's alpha exactly matches front (including the outer antialias).
back.putalpha(front.getchannel('A').transpose(Image.Transpose.FLIP_LEFT_RIGHT))
back.save(OUT/'materialless_badge_tree_back.png', optimize=True)
# The outer .5 alpha contour is the physical extruded boundary. Resample at
# uniform arclength and orient clockwise in screen coordinates (positive area).
alpha=np.asarray(front.getchannel('A'), dtype=float)/255
line=max(contourpy.contour_generator(z=alpha).lines(.5), key=len)
if not np.allclose(line[0],line[-1]):
    line=np.vstack([line,line[0]])
if np.sum(line[:-1,0]*line[1:,1]-line[1:,0]*line[:-1,1])<0:
    line=line[::-1]
s=np.concatenate([[0],np.cumsum(np.linalg.norm(np.diff(line,axis=0),axis=1))])
n=168
points=np.column_stack([np.interp(np.linspace(0,s[-1],n,endpoint=False),s,line[:,i]) for i in range(2)])
points=(points-256)/256
values=[f'{v:.5f}f' for v in points.flatten()]
lines=['        '+', '.join(values[i:i+12])+',' for i in range(0,len(values),12)]
JAVA.write_text('package app.exteraless.badges;\n\n/** Clockwise outer edge sampled from the 2027 tree artwork. */\nfinal class CollectibleTreeOutline {\n    static final float[] OUTLINE = {\n'+'\n'.join(lines)+'\n    };\n    private CollectibleTreeOutline() {}\n}\n')
assert np.array_equal(np.asarray(front.getchannel('A'))[:,::-1],np.asarray(back.getchannel('A')))
print('Tree front/back generated; mirrored alpha verified,',n,'mesh points')
