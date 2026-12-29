#!/usr/bin/env python3
"""Original lacquered miniatures, following the three supplied instrument silhouettes.

The perimeter coordinates below trace the isolated instruments in the user's
references. They are in upright model space; no original image pixels, logos,
character artwork or musical material are embedded in these new textures.
Hardware reference (manufacturer specifications, not copied imagery):
Gibson Les Paul Standard 50s Heritage Cherry Sunburst:
https://www.gibson.com/products/gibson-les-paul-standard-50s-figured-top-heritage-cherry-sunburst
Fender MIJ Traditional 60s Jazz Bass Left-Hand:
https://jp.fender.com/products/made-in-japan-traditional-60s-jazz-bass-left-handed
Fender MIJ Traditional 70s Mustang Candy Apple Red:
https://jp.fender.com/en/products/made-in-japan-traditional-70s-mustang
"""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import distance_transform_edt, gaussian_filter, gaussian_filter1d, label
from svgpathtools import parse_path
import contourpy

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'TMessagesProj/src/main/res/drawable-nodpi'
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/badges/CollectibleGuitarOutline.java'
SIZE,SS,W,H=512,6,128,328
Y,X=np.indices((H*SS,W*SS),dtype=np.float32); X/=SS;Y/=SS
TRACES={
    'yui': '56.92,2.00 61.00,1.31 62.00,1.90 64.00,1.93 65.00,1.27 71.00,3.49 72.00,3.44 73.00,4.18 76.00,4.18 77.00,3.36 78.00,3.76 79.03,5.00 78.42,6.00 78.32,11.00 80.00,11.29 81.00,10.48 83.00,10.42 85.83,13.00 86.10,14.00 85.35,19.00 84.45,20.00 85.38,21.00 86.10,24.00 85.78,27.00 84.63,28.00 84.69,29.00 85.86,30.00 86.10,31.00 86.12,35.00 83.00,38.07 80.00,38.06 79.00,37.37 77.00,37.41 76.62,38.00 77.58,39.00 77.50,41.00 78.47,44.00 76.00,45.19 75.00,45.10 73.97,46.00 74.09,47.00 72.48,49.00 72.60,57.00 71.75,58.00 72.42,59.00 72.53,61.00 72.47,90.00 73.37,91.00 73.46,93.00 72.52,96.00 72.46,100.00 73.43,101.00 73.36,132.00 74.13,133.00 73.45,134.00 73.38,142.00 74.08,143.00 73.98,182.00 74.65,183.00 74.55,187.00 77.00,189.51 79.00,190.10 81.00,191.50 83.00,191.02 87.00,187.27 88.00,187.38 89.00,186.44 90.00,186.56 91.00,185.69 93.00,185.21 98.00,185.14 100.82,188.00 100.74,189.00 101.57,190.00 101.45,198.00 100.75,199.00 100.31,202.00 99.00,203.26 98.65,205.00 96.56,207.00 96.60,208.00 95.00,210.03 94.52,212.00 93.65,213.00 93.16,215.00 93.35,220.00 93.80,222.00 98.00,226.06 98.70,227.00 98.59,228.00 104.56,234.00 105.27,235.00 105.21,236.00 109.28,240.00 109.66,242.00 111.76,244.00 112.32,246.00 113.36,247.00 115.08,252.00 115.03,254.00 115.63,255.00 115.56,259.00 116.47,260.00 116.54,269.00 115.61,270.00 115.67,274.00 115.02,275.00 115.08,277.00 114.80,278.00 113.62,279.00 112.14,285.00 110.11,287.00 110.20,288.00 108.37,290.00 107.83,292.00 100.79,299.00 100.00,299.62 99.00,299.47 96.00,302.48 94.00,302.92 93.00,304.01 91.00,304.51 89.00,306.02 86.00,306.63 84.00,308.26 79.00,309.47 78.00,310.42 76.00,310.37 72.00,311.56 70.00,311.49 69.00,312.48 68.00,312.39 67.00,313.10 63.00,313.11 62.00,313.69 47.00,313.64 46.00,313.13 44.00,313.18 41.00,311.77 38.00,311.62 37.00,310.85 34.00,310.42 33.00,309.48 32.00,309.56 29.00,308.37 28.00,307.41 27.00,307.53 25.00,305.94 24.00,306.06 20.80,303.00 18.36,302.00 10.41,294.00 10.52,293.00 7.69,290.00 7.32,288.00 6.26,287.00 5.68,285.00 4.58,284.00 3.92,279.00 3.38,278.00 3.47,276.00 2.62,275.00 2.57,272.00 1.76,271.00 1.76,264.00 2.51,263.00 2.53,258.00 3.46,256.00 3.37,254.00 4.57,250.00 6.78,247.00 6.70,246.00 8.78,244.00 9.28,242.00 12.42,239.00 12.81,237.00 22.00,227.97 22.45,226.00 24.55,224.00 24.46,223.00 25.21,222.00 25.39,216.00 24.67,215.00 24.56,212.00 23.64,211.00 23.25,208.00 21.51,206.00 21.03,203.00 19.46,201.00 19.58,200.00 18.71,199.00 18.78,195.00 18.23,194.00 18.77,191.00 18.71,186.00 19.58,185.00 19.46,184.00 21.03,182.00 20.92,181.00 28.00,173.70 30.00,173.26 31.00,172.38 32.00,172.53 34.00,170.84 36.00,170.88 40.00,169.50 42.00,169.57 43.00,168.68 48.00,168.70 49.43,168.00 49.38,163.00 49.98,160.00 49.37,159.00 49.97,152.00 49.90,61.00 49.93,59.00 50.53,58.00 50.58,52.00 49.69,49.00 46.59,46.00 45.00,45.69 44.37,45.00 45.35,38.00 43.00,38.06 40.57,37.00 40.18,31.00 41.46,28.00 40.35,27.00 40.11,22.00 41.59,20.00 40.11,18.00 40.18,14.00 40.30,13.00 42.33,11.00 44.51,10.00 43.49,7.00 46.00,4.60 47.00,4.72 49.00,3.42 53.00,4.17 56.00,3.13 56.92,2.00',
    'mio': '54.73,2.00 58.00,1.74 59.00,2.59 64.00,2.50 68.00,6.16 71.00,5.47 74.00,6.34 74.52,7.00 74.40,8.00 75.78,9.00 75.65,12.00 74.50,13.00 75.00,13.98 76.09,14.00 76.48,16.00 77.43,17.00 77.26,19.00 76.02,20.00 75.77,21.00 78.63,24.00 78.18,29.00 80.20,31.00 80.11,32.00 80.72,33.00 80.52,34.00 79.45,35.00 79.51,36.00 82.38,39.00 82.38,42.00 81.43,43.00 83.60,46.00 83.60,49.00 82.82,50.00 82.87,51.00 82.00,52.20 81.00,52.10 79.81,53.00 78.00,57.71 75.58,59.00 75.77,61.00 75.22,62.00 75.69,101.00 76.57,103.00 75.68,104.00 75.71,110.00 76.57,111.00 76.50,115.00 75.70,117.00 76.58,118.00 76.50,147.00 77.31,149.00 76.43,150.00 77.30,151.00 77.42,153.00 76.48,156.00 77.44,157.00 77.33,182.00 78.00,182.40 78.40,182.00 78.63,180.00 80.22,177.00 80.16,173.00 80.64,171.00 86.00,165.66 89.00,164.47 91.00,164.54 92.00,163.79 100.00,163.77 101.00,165.05 103.00,165.47 104.00,166.55 105.98,167.00 106.89,168.00 107.48,170.00 109.53,172.00 109.95,174.00 111.23,175.00 111.92,183.00 112.58,184.00 111.78,187.00 112.63,188.00 111.79,190.00 111.79,195.00 111.32,197.00 110.44,198.00 110.50,200.00 109.63,202.00 109.20,206.00 108.39,207.00 108.52,208.00 107.62,209.00 105.50,216.00 105.57,218.00 104.71,219.00 104.24,221.00 104.27,225.00 103.42,226.00 104.26,228.00 104.26,231.00 105.54,236.00 106.42,237.00 106.32,238.00 107.25,239.00 107.67,241.00 108.52,242.00 109.11,245.00 110.52,247.00 110.45,249.00 111.86,251.00 111.79,253.00 113.40,255.00 114.60,260.00 116.30,264.00 116.87,270.00 117.55,271.00 117.50,277.00 118.39,279.00 117.46,280.00 117.57,284.00 116.70,285.00 116.29,289.00 114.68,291.00 113.69,295.00 111.63,297.00 111.21,299.00 107.00,303.16 105.00,303.64 102.00,306.60 101.00,306.48 100.21,307.00 98.00,309.35 96.00,309.72 95.00,310.77 94.00,310.75 92.00,312.44 91.00,312.34 88.00,313.60 85.00,313.64 84.00,314.53 82.00,314.45 79.00,315.51 73.00,315.74 72.00,316.57 71.00,316.45 70.00,317.42 66.00,317.32 65.00,317.94 45.00,317.94 44.00,317.32 40.00,317.42 39.00,316.45 36.00,316.33 35.00,315.67 31.00,315.26 30.00,314.49 29.00,314.50 24.00,311.46 23.00,311.60 21.00,309.68 19.00,309.31 16.84,307.00 15.00,306.60 7.38,299.00 7.42,298.00 5.19,295.00 5.27,294.00 4.41,293.00 4.55,292.00 3.58,291.00 3.66,290.00 2.44,287.00 2.48,280.00 1.50,279.00 1.50,277.00 2.48,276.00 2.38,271.00 5.28,263.00 5.69,259.00 7.42,257.00 7.53,254.00 8.60,253.00 10.76,245.00 12.04,244.00 13.59,238.00 14.50,237.00 14.37,236.00 15.12,235.00 15.60,231.00 15.12,222.00 13.48,220.00 12.88,217.00 10.62,213.00 10.20,209.00 8.53,205.00 8.52,201.00 9.34,200.00 9.42,197.00 10.22,196.00 10.62,193.00 12.37,191.00 12.29,190.00 17.20,185.00 22.00,182.90 25.00,182.35 34.00,182.77 39.18,188.00 39.13,189.00 40.00,190.24 40.57,187.00 44.00,183.54 47.00,182.77 50.00,183.04 50.50,182.00 50.49,180.00 49.58,178.00 50.53,177.00 50.42,156.00 51.23,155.00 51.23,152.00 50.39,151.00 51.22,149.00 51.22,115.00 51.70,110.00 51.16,109.00 51.68,106.00 51.63,87.00 52.55,86.00 52.56,84.00 51.64,83.00 51.66,79.00 52.52,77.00 52.55,74.00 51.62,73.00 52.46,72.00 52.50,65.00 52.00,63.96 51.00,64.13 50.42,63.00 50.51,61.00 49.57,59.00 49.62,56.00 48.10,51.00 45.42,50.00 44.56,49.00 44.68,48.00 43.98,47.00 44.59,45.00 44.57,42.00 46.28,40.00 46.71,37.00 47.43,36.00 48.51,32.00 49.59,31.00 49.54,30.00 50.66,27.00 51.69,26.00 52.54,23.00 52.00,22.46 48.00,21.45 44.59,18.00 43.37,15.00 43.37,9.00 44.29,8.00 44.70,6.00 46.00,4.70 48.00,4.30 49.00,3.35 50.00,3.46 51.00,2.60 54.00,2.55 54.73,2.00',
    'azusa': '56.62,2.00 58.00,1.74 60.00,2.50 62.00,2.46 63.00,3.46 64.00,3.34 64.93,4.00 67.00,6.16 70.00,5.47 73.00,6.36 74.28,8.00 74.84,10.00 73.53,13.00 74.00,13.98 75.09,14.00 75.48,16.00 76.43,17.00 76.26,19.00 75.02,20.00 74.77,21.00 77.63,24.00 77.18,29.00 79.20,31.00 79.20,34.00 78.46,35.00 78.51,36.00 80.56,38.00 80.44,39.00 81.25,40.00 80.50,43.00 82.53,47.00 82.60,49.00 81.20,52.00 80.00,52.10 78.81,53.00 78.40,55.00 74.28,59.00 74.30,77.00 74.77,81.00 74.20,82.00 74.75,85.00 74.69,118.00 75.50,120.00 75.45,153.00 76.40,154.00 76.33,182.00 77.05,183.00 77.63,180.00 79.22,177.00 79.16,173.00 79.64,171.00 85.00,165.81 88.00,165.40 89.00,164.46 93.00,164.56 94.00,163.67 96.00,163.67 97.00,164.56 99.00,164.50 102.00,165.47 104.00,167.50 105.00,167.37 105.89,168.00 106.48,170.00 108.53,172.00 108.95,174.00 110.23,175.00 110.30,178.00 110.85,179.00 110.82,193.00 109.50,197.00 109.56,199.00 108.62,200.00 108.49,203.00 107.43,206.00 107.52,208.00 106.62,209.00 104.43,217.00 103.68,218.00 103.27,225.00 102.43,226.00 102.41,228.00 103.27,229.00 103.43,232.00 104.54,236.00 105.42,237.00 105.32,238.00 106.25,239.00 106.67,241.00 107.52,242.00 107.40,243.00 108.20,244.00 108.61,247.00 109.55,248.00 109.44,249.00 110.25,250.00 110.79,253.00 112.40,255.00 113.49,259.00 113.59,262.00 114.55,263.00 114.41,264.00 115.28,265.00 115.70,271.00 116.57,272.00 116.52,282.00 115.71,284.00 115.00,289.78 113.68,291.00 113.26,293.00 112.36,294.00 112.50,295.00 109.56,298.00 109.16,300.00 107.00,302.20 105.00,302.58 101.00,306.60 100.00,306.48 99.21,307.00 97.00,309.35 90.00,311.87 89.00,313.00 84.00,313.64 81.00,315.27 72.00,315.74 71.00,316.56 69.00,316.49 67.00,317.38 64.00,317.35 62.00,317.89 46.00,317.89 44.00,317.34 39.00,317.42 38.00,316.45 37.00,316.57 36.00,315.76 31.00,315.21 30.00,314.41 29.00,314.54 28.00,313.54 25.00,313.06 23.00,311.46 22.00,311.60 20.00,309.68 18.00,309.31 15.00,306.13 13.00,305.64 7.36,300.00 6.83,298.00 4.19,295.00 4.27,294.00 3.41,293.00 3.55,292.00 2.58,291.00 2.06,289.00 1.92,286.00 1.38,285.00 1.37,272.00 2.08,271.00 2.03,269.00 4.28,263.00 4.73,260.00 5.58,259.00 5.45,258.00 6.42,257.00 6.53,254.00 7.60,253.00 9.76,245.00 11.04,244.00 12.59,238.00 13.50,237.00 13.37,236.00 14.68,233.00 14.43,225.00 13.35,221.00 12.48,220.00 12.60,219.00 11.79,218.00 11.38,215.00 9.62,213.00 9.21,210.00 8.40,209.00 8.24,206.00 7.53,205.00 7.52,201.00 8.34,200.00 8.42,197.00 9.22,196.00 9.62,193.00 11.37,191.00 11.29,190.00 16.20,185.00 21.00,182.90 23.00,182.39 29.00,182.33 34.00,183.64 38.18,188.00 38.13,189.00 39.00,190.24 39.57,187.00 43.00,183.54 46.00,183.50 47.00,182.77 49.00,183.04 49.50,182.00 49.48,168.00 50.22,166.00 50.23,162.00 49.42,161.00 49.40,159.00 50.22,158.00 50.19,127.00 50.72,126.00 50.09,123.00 50.73,122.00 50.72,120.00 50.08,119.00 50.66,118.00 50.66,89.00 51.54,87.00 51.56,84.00 50.64,83.00 50.64,80.00 51.51,79.00 51.50,65.00 51.00,63.96 50.00,64.13 49.42,63.00 49.53,58.00 48.58,57.00 48.51,54.00 47.90,52.00 46.00,50.04 44.00,49.55 42.98,47.00 43.47,46.00 43.58,43.00 44.55,42.00 44.42,41.00 45.28,40.00 45.71,37.00 46.43,36.00 47.51,32.00 48.59,31.00 49.66,27.00 50.69,26.00 51.54,23.00 51.00,22.46 47.00,21.45 43.59,18.00 42.37,15.00 42.37,9.00 43.29,8.00 43.70,6.00 45.00,4.70 47.00,4.30 48.00,3.36 50.00,3.42 52.00,2.50 56.62,2.00',}
C={
'yui':dict(head=50,body=168,neck=(62.5,50,62.5,200,7.0,8.5),strings=6,bridge=250,
           lacquer=[(0,(255,207,80)),(.38,(242,162,36)),(.72,(161,37,28)),(1,(85,12,24))],
           rear=(122,33,30),neckwood=(94,40,32),headcolor=(39,32,28),center=(66,252),anchor=(64,283),
           guard='M73,198 Q79,200 82,205 L87,225 L96,245 Q100,252 92,251 L77,249 L73,234 Z',
           tuners=[(45,16),(45,24),(45,33),(81,16),(81,24),(81,33)]),
'mio':dict(head=62,body=162,neck=(66,62,66.4,212,7.1,8.6),strings=4,bridge=280,
           lacquer=[(0,(237,171,79)),(.35,(215,122,41)),(.68,(119,50,26)),(1,(30,19,23))],
           rear=(69,33,27),neckwood=(177,121,67),headcolor=(214,169,100),center=(80,263),anchor=(66,281),
           guard='M58,183 Q42,183 41,204 Q43,217 27,207 Q23,205 27,218 Q40,236 22,260 Q14,278 24,282 Q30,281 35,270 Q39,258 53,257 L80,257 Q96,255 89,246 L81,228 Q83,207 79,196 L74,191 Z',
           tuners=[(73,13),(76,24),(79,35),(81,46)]),
'azusa':dict(head=62,body=162,neck=(66,62,65.6,210,7.2,8.7),strings=6,bridge=259,
           lacquer=[(0,(192,35,67)),(.48,(168,14,54)),(.78,(118,9,38)),(1,(69,8,27))],
           rear=(112,12,39),neckwood=(178,129,78),headcolor=(156,19,67),center=(72,259),anchor=(62,283),
           guard='M33,190 Q33,204 47,208 L61,208 Q70,207 79,198 Q84,196 84,203 Q78,226 87,243 Q94,259 82,265 L75,266 Q63,261 47,267 Q30,272 29,283 Q24,294 23,288 Q22,281 29,260 Q42,232 33,211 Q27,201 33,190 Z',
           tuners=[(69,12),(72,20),(75,27),(77,34),(79,42),(81,49)])
}

def polygon(points):
    im=Image.new('L',(W*SS,H*SS));ImageDraw.Draw(im).polygon([(round(x*SS),round(y*SS)) for x,y in points],fill=255)
    return np.asarray(im)>0
def path(d):
    pts=[]
    for seg in parse_path(d):
        pts.extend((seg.point(t).real,seg.point(t).imag) for t in np.linspace(0,1,max(4,int(seg.length(error=.03)*SS/2)),endpoint=False))
    return polygon(pts)
def shape(box,r=None):
    im=Image.new('L',(W*SS,H*SS));draw=ImageDraw.Draw(im);b=tuple(round(v*SS) for v in box)
    if r is None:draw.ellipse(b,fill=255)
    else:draw.rounded_rectangle(b,radius=round(r*SS),fill=255)
    return np.asarray(im)>0
def color(t,stops):
    return np.stack([np.interp(t,[s[0] for s in stops],[s[1][k] for s in stops]) for k in range(3)],axis=-1).astype(np.float32)
def relief(mask,base,depth):
    d=distance_transform_edt(mask).astype(np.float32)/SS
    h=np.sqrt(np.clip(d/depth,0,1));dy,dx=np.gradient(gaussian_filter(h,2.1))
    light=np.clip((-dx-.85*dy)*SS*6.5,-.35,.43)
    rim=.72+.28*np.clip(d/.9,0,1)
    return np.clip(np.asarray(base,dtype=np.float32)*(rim*(1+light))[...,None],0,255).astype(np.uint8)
def paint(im,mask,base,depth=2):
    ys,xs=np.nonzero(mask)
    if not len(xs):return im
    sl=(slice(max(0,ys.min()-10),min(H*SS,ys.max()+11)),slice(max(0,xs.min()-10),min(W*SS,xs.max()+11)))
    m=mask[sl];b=np.asarray(base);rgb=relief(m,b[sl] if b.ndim==3 else b,depth)
    a=np.asarray(im).copy();tile=a[sl];tile[m,:3]=rgb[m];tile[m,3]=255
    return Image.fromarray(a,'RGBA')
def rect(im,b,r,col):return paint(im,shape(b,r),col,max(.6,r))
def ellipse(im,b,col):return paint(im,shape(b),col,1.3)
def line(im,pts,col,w):
    ImageDraw.Draw(im).line([(round(a*SS),round(b*SS)) for a,b in pts],fill=col,width=max(1,round(w*SS)),joint='curve')
def metal(im,b,r):
    t=np.clip((Y-b[1])/(b[3]-b[1]),0,1)
    c=color(t,[(0,(75,74,72)),(.13,(250,244,227)),(.32,(183,187,190)),(.47,(246,248,255)),(.64,(121,128,134)),(1,(57,60,65))])
    return paint(im,shape(b,r),c,1.1)

def sampled_curve(curve, count):
    if not np.allclose(curve[0],curve[-1]):
        curve=np.vstack([curve,curve[0]])
    # Drop duplicates before interpolation; all samples remain periodic.
    keep=np.r_[True,np.linalg.norm(np.diff(curve,axis=0),axis=1)>1e-8]
    curve=curve[keep]
    s=np.r_[0,np.cumsum(np.linalg.norm(np.diff(curve,axis=0),axis=1))]
    return np.column_stack([np.interp(np.linspace(0,s[-1],count,endpoint=False),s,curve[:,i]) for i in range(2)])

def smooth_trace(trace):
    # The original low-resolution black perimeter was pixel-staircased.
    # Filter a uniform arclength curve, not the uneven raster trace vertices.
    points=sampled_curve(trace,4096)
    spacing=np.mean(np.linalg.norm(np.roll(points,-1,axis=0)-points,axis=1))
    fine=gaussian_filter1d(points,.50/spacing,axis=0,mode='wrap')
    soft=gaussian_filter1d(points,1.05/spacing,axis=0,mode='wrap')
    # Preserve the intentionally scalloped tuning pegs at the headstock;
    # remove accidental small steps from the long neck and rounded body.
    blend=np.clip((points[:,1]-48)/24,0,1)[:,None]
    return fine*(1-blend)+soft*blend

def fit_alpha(im, alpha):
    # Keep existing hardware/art. Extend the nearest opaque color into a
    # subpixel change at the shared contour instead of exposing dark holes.
    rgba=np.array(im)
    mask=rgba[:,:,3]>=128
    outside=(~mask)&(np.asarray(alpha)>0)
    if np.any(outside):
        nearest=distance_transform_edt(~mask,return_distances=False,return_indices=True)
        rgba[outside,:3]=rgba[nearest[0][outside],nearest[1][outside],:3]
    rgba[:,:,3]=np.asarray(alpha)
    return Image.fromarray(rgba,'RGBA')

def build(name,c):
    trace=np.array([tuple(map(float,s.split(','))) for s in TRACES[name].split()])
    raw=Image.fromarray(polygon(trace).astype(np.uint8)*255)
    # Preserve the approval-time framing and proportions while smoothing.
    box=raw.rotate(45,resample=Image.Resampling.BICUBIC,expand=True).getbbox()
    outer=polygon(smooth_trace(trace))
    d=distance_transform_edt(outer)/SS
    alpha=Image.fromarray(outer.astype(np.uint8)*255)
    blank=Image.new('RGBA',(W*SS,H*SS))
    front=paint(blank,outer,(99,52,43) if name=='azusa' else c['neckwood'],2.8)
    back=paint(blank,outer,c['neckwood'],2.8)
    body=outer&(Y>=c['body'])
    cx,cy=c['center']
    rad=np.sqrt(((X-cx)/53)**2+((Y-cy)/72)**2)
    if name=='yui':
        # Golden flamed maple with a thin oxblood burst, not a generic round body.
        # Bookmatched flame maple: alternating bands bend symmetrically
        # around the seam. The grain is visible only in the maple top.
        fold=np.abs(X-62.5)
        flame=(np.sin(Y*.60+np.sin(fold*.14)*2.1)*4.8 +
               np.sin(Y*1.36+np.sin(fold*.09)*2.4)*1.7)
        t=np.clip(.7*rad+.3*(1-np.clip(d/29,0,1)),0,1)
    elif name=='mio':
        flame=1.6*np.sin(X*1.22+np.sin(Y*.075))
        t=np.clip(.67*rad+.33*(1-np.clip(d/27,0,1)),0,1)
    else:
        flame=np.sin(X*.71+Y*.05)*.75
        t=np.clip(.67*rad+.33*(1-np.clip(d/22,0,1)),0,1)
    # Studio softbox: a broad reflection with a smaller inner highlight and
    # a low warm bounce, keeping the characteristic burst / candy-red finish.
    gloss=23*np.exp(-(((X-29)/14)**2+((Y-226)/48)**2))
    gloss+=20*np.exp(-(((X-27-.08*(Y-228))/4.5)**2+((Y-228)/36)**2))
    gloss+=8*np.exp(-(((X-93)/16)**2+((Y-285)/28)**2))
    lacquer=np.clip(color(t,c['lacquer'])+flame[...,None]+gloss[...,None],0,255)
    front=paint(front,body,(60,26,27) if name!='mio' else (29,22,24),2.7)
    edge=body&(d>1.3)
    front=paint(front,edge,lacquer,4.0)
    if name=='yui':
        # Delicate cream binding on outer contour of the actual single-cut body.
        ring=(d>1.3)&(d<2.1)&body&(Y>174)
        front=paint(front,ring,(189,146,91),.55)
    grain=(np.sin(X*.72+np.sin(Y*.045)*1.2)*1.4+
           np.sin(X*.21+np.sin(Y*.023)*1.7)*1.8)
    rearcol=np.clip(np.array(c['rear'])+grain[...,None]+20*np.exp(-(((X-41)/40)**2+((Y-241)/81)**2))[...,None],0,255)
    back=paint(back,body, rearcol,4.5)
    # Headstock, tuners and neck are confined to the traced shape.
    head=outer&(Y<c['head'])
    front=paint(front,head,c['headcolor'],2.3)
    back=paint(back,head,c['neckwood'],2.3)
    # Rear maple necks get longitudinal grain; Les Paul's mahogany stays dark.
    neck_back=outer & (Y>=c['head']) & (Y<c['body'])
    stripe=np.exp(-((X-c['neck'][0]+3)/6)**2)*17+np.sin(X*.9+Y*.018)*1.8
    neck_col=np.clip(np.array(c['neckwood'])+stripe[...,None],0,255)
    back=paint(back,neck_back,neck_col,3.8)
    for tx,ty in c['tuners']:
        button=(tx-3.1,ty-1.9,tx+3.1,ty+1.9)
        if name=='mio':
            button=(tx-3.7,ty-2.6,tx+3.7,ty+2.6)
        front=metal(front,button,1.3)
        back=metal(back,button,1.3)
        shaft=(tx-2.0,ty-3.0,tx+2.0,ty+3.0)
        back=metal(back,shaft,.9)
        back=ellipse(back,(tx-.65,ty-.65,tx+.65,ty+.65),(75,69,67))
    # Guard geometry is traced against instrument reference; hardware redrawn.
    guard=path(c['guard'])
    if name=='mio':
        # Irregular amber islands in the brown tortoiseshell, rather than
        # a repeating grid. Deterministic field for reproducible assets.
        tex=(np.sin(X*.35+np.sin(Y*.29)*2.3)+np.sin(Y*.43+np.sin(X*.38)*2)+.55*np.sin((X+Y)*.55))*.18+.47
        col=color(np.clip(tex,0,1),[(0,(30,13,15)),(.53,(59,22,20)),(.75,(120,48,29)),(1,(181,99,47))])
    elif name=='azusa':
        pearlescence=np.sin(X*.92+2*np.sin(Y*.63))+np.sin(Y*.8+np.sin(X*.48)*1.7)
        col=np.clip(np.array((235,234,225))+pearlescence[...,None]*2.8,0,255)
    else:col=(242,229,190)
    front=paint(front,guard,col,1.55)
    # Pickguard screw heads, keeping the original guard boundaries intact.
    guard_points={'yui':[(80,211),(88,242)],'mio':[(47,195),(32,223),(28,268),(84,249)],
                  'azusa':[(39,201),(79,205),(82,254),(32,273)]}
    for px,py in guard_points[name]:
        if guard[round(py*SS),round(px*SS)]:
            front=ellipse(front,(px-.95,py-.95,px+.95,py+.95),(163,159,153))
            line(front,[(px-.55,py),(px+.55,py)],(67,66,64,255),.3)
    cx,nut,ex,end,w0,w1=c['neck']
    fret=polygon([(cx-w0,nut),(cx+w0,nut),(ex+w1,end),(ex-w1,end)])
    # The bound Les Paul fretboard is rosewood, as are both Fenders.
    # Dark longitudinal pore detail stays small beneath the strings.
    wood=np.clip(np.array((55,41,34))+(np.sin(X*1.22+Y*.018)*2.3)[...,None],0,255)
    if name=='yui':
        front=paint(front,polygon([(cx-w0-.7,nut),(cx+w0+.7,nut),(ex+w1+.7,end),(ex-w1-.7,end)]),(214,192,146),.5)
    front=paint(front,fret,wood,1.2)
    fret_count=20 if name=='mio' else 22
    for i in range(1,fret_count+1):
        frac=(1-2**(-i/12))/(1-2**(-fret_count/12));fy=nut+(end-nut-2)*frac
        hw=w0+(w1-w0)*frac; middle=cx+(ex-cx)*frac
        line(front,[(middle-hw,fy+.25),(middle+hw,fy+.25)],(28,27,28,255),.75)
        line(front,[(middle-hw,fy),(middle+hw,fy)],(202,195,181,255),.48)
        if i in (3,5,7,9,12,15,17,19,21):
            fy-=3 if i<12 else 1.8
            if name=='yui':
                ImageDraw.Draw(front).polygon([(int(a*SS),int(b*SS)) for a,b in [(middle-3.5,fy-1.1),(middle+3.5,fy-1.1),(middle+4,fy+1.1),(middle-4,fy+1.1)]],fill=(199,199,177,255))
            else:
                for dx in ((-2.7,2.7) if i==12 else (0,)):
                    dd=ImageDraw.Draw(front)
                    dd.ellipse(((middle+dx-.8)*SS,(fy-.8)*SS,(middle+dx+.8)*SS,(fy+.8)*SS),fill=(199,191,173,255))
    front=rect(front,(cx-w0-.5,nut-.9,cx+w0+.5,nut+.5),.4,(228,220,192))
    for py in ((205,235) if name=='yui' else (222,263) if name=='mio' else (221,238)):
        if name=='yui':
            front=rect(front,(ex-15.3,py-6.1,ex+15.3,py+6.1),1.2,(203,178,132))
            front=metal(front,(ex-13.2,py-4.9,ex+13.2,py+4.9),.7)
            # Cream pickup rings, each with a screw at either end.
            for px in (ex-14,ex+14):
                front=ellipse(front,(px-.7,py-.7,px+.7,py+.7),(111,105,95))
        else:
            # Slim angled single coils, like the supplied offset bodies.
            front=paint(front,polygon([(ex-13,py+.5),(ex+13,py-3),(ex+13,py+3),(ex-13,py+6.5)]),(47,46,46) if name=='mio' else (219,217,207),.8)
            if name=='azusa':
                # Separate two pickup selector sliders above the guard.
                front=rect(front,(ex+12,py-9,ex+17,py-5),.8,(58,55,53))
                front=rect(front,(ex+13,py-8.3,ex+16,py-6.7),.3,(157,151,143))
        for j in range(c['strings']):
            px=ex+(j-(c['strings']-1)/2)*(3.4 if name!='mio' else 5.2)
            yy=py+1.5 if name=='yui' else py+1.6-(px-ex)*.15
            front=ellipse(front,(px-.66,yy-.66,px+.66,yy+.66),(90,85,79) if name=='yui' else (166,162,154) if name=='mio' else (95,91,87))
            if name=='mio':
                front=ellipse(front,(px-.66,yy+1.65,px+.66,yy+2.97),(166,162,154))
    bridge=c['bridge']
    # Bridge families are different: Tune-o-matic, four-saddle Jazz,
    # and Mustang floating bridge with vibrato tailpiece.
    if name=='mio':
        front=metal(front,(ex-14.4,bridge-6,ex+14.4,bridge+8),1.4)
    else:
        front=metal(front,(ex-13.8,bridge-2.8,ex+13.8,bridge+2.8),1.2)
    for j in range(c['strings']):
        saddle_x=ex+(j-(c['strings']-1)/2)*(3.2 if name!='mio' else 5.1)
        front=rect(front,(saddle_x-1.1,bridge-2.4,saddle_x+1.1,bridge+2.4),.45,(174,174,172))
        line(front,[(saddle_x-.9,bridge+.65),(saddle_x+.9,bridge+.65)],(66,64,65,255),.38)
    if name=='yui':
        front=metal(front,(ex-15,bridge+12,ex+15,bridge+17),1.6)
        for px,py in ((100,253),(91,265),(101,271),(90,279)):
            front=ellipse(front,(px-3.4,py-3.4,px+3.4,py+3.4),(186,128,30))
            front=ellipse(front,(px-2.15,py-2.15,px+2.15,py+2.15),(242,192,82))
            for a in range(0,360,60):
                rad=math.radians(a)
                line(front,[(px+2.35*math.cos(rad),py+2.35*math.sin(rad)),(px+3*math.cos(rad),py+3*math.sin(rad))],(255,215,114,255),.35)
        front=ellipse(front,(37,185,44.5,192.5),(214,157,49))
        line(front,[(40.7,188),(44,183)],(237,201,125,255),1.2)
    else:
        # Distinct chromed control plates, as on the actual Fender instruments.
        plate=path('M39,247 Q44,252 39,260 L31,277 Q28,283 23,279 Q20,276 23,270 L30,252 Q34,245 39,247 Z' if name=='mio' else
                   'M38,250 Q44,255 38,265 L30,283 Q27,287 23,284 Q20,281 24,275 L29,257 Q32,250 38,250 Z')
        plate_color=color(np.clip((X-20)/25,0,1),[(0,(76,78,82)),(.25,(188,191,190)),(.54,(242,243,235)),(1,(106,111,113))])
        front=paint(front,plate,plate_color,1.0)
        if name=='azusa':
            front=metal(front,(ex-14,bridge+4,ex+14,bridge+13),2.5)
            front=metal(front,(ex-7,bridge+8,ex+7,bridge+10.2),.9)
        for px,py in (((35,254),(30,263),(26,272)) if name=='mio' else ((35,259),(29,270))):
            front=ellipse(front,(px-2.8,py-2.8,px+2.8,py+2.8),(42,39,37))
            line(front,[(px-.8,py-.9),(px+.7,py-.9)],(132,126,118,255),.34)
        px,py=(24,277) if name=='mio' else (26,279)
        front=ellipse(front,(px-1.4,py-1.4,px+1.4,py+1.4),(50,48,46))
        front=ellipse(front,(px-.8,py-.8,px+.8,py+.8),(17,16,15))
    n=c['strings']
    # Strings and metallic headstock posts; count stays six/four/six.
    for j in range(n):
        pos=cx+(j-(n-1)/2)*(2.2 if n==6 else 3.2)
        dest=ex+(j-(n-1)/2)*(3.2 if n==6 else 5.1)
        tx,ty=c['tuners'][n+2-j if name=='yui' and j>=3 else j];postx=(tx+cx)*.5
        front=ellipse(front,(postx-1.2,ty-1.2,postx+1.2,ty+1.2),(178,175,169))
        string_end=bridge+15 if name=='yui' else bridge+11 if name=='azusa' else bridge+5
        line(front,[(postx,ty),(pos,nut),(dest,bridge+1),(dest,string_end)],(40,34,32,255),.5+(n-j)*.055)
        line(front,[(postx-.1,ty),(pos-.1,nut),(dest-.1,bridge+1),(dest-.1,string_end)],(211,204,189,255),.25+(n-j)*.046)
    if name!='yui':
        back=metal(back,(ex-9,end-29,ex+9,end-11),2)
        for px in (ex-6,ex+6):
            for py in (end-26,end-14):back=ellipse(back,(px-.7,py-.7,px+.7,py+.7),(68,65,66))
    else:
        # Recessed rear switch and control cavities; leave the number area clear.
        back=ellipse(back,(31,182,45,196),(52,38,34))
        back=paint(back,path('M92,240 Q102,242 105,256 L101,271 Q96,280 87,283 Q82,280 83,274 L87,250 Q88,243 92,240 Z'),(54,36,32),1.3)
        for px,py in ((38,184),(38,194),(92,244),(102,255),(100,270),(87,280)):
            back=ellipse(back,(px-.8,py-.8,px+.8,py+.8),(124,113,99))
        heel=path('M52,156 L73,156 L74,183 Q71,198 63,201 Q53,198 50,185 Z')&outer
        back=paint(back,heel,(109,44,32),3.4)
    # Exact shared contour; no detached decoration. Rear engraving sits on uninterrupted wood.
    front.putalpha(alpha);back.putalpha(alpha)
    marker=Image.new('L',front.size); ax,ay=c['anchor']
    ImageDraw.Draw(marker).ellipse(((ax-1)*SS,(ay-1)*SS,(ax+1)*SS,(ay+1)*SS),fill=255)
    front=front.rotate(45,resample=Image.Resampling.BICUBIC,expand=True)
    back=back.rotate(45,resample=Image.Resampling.BICUBIC,expand=True)
    marker=marker.rotate(45,resample=Image.Resampling.BICUBIC,expand=True)
    scale=466/max(box[2]-box[0],box[3]-box[1]);sz=(round((box[2]-box[0])*scale),round((box[3]-box[1])*scale));offset=((512-sz[0])//2,(512-sz[1])//2)
    def finish(im):
        a=Image.new(im.mode,(SIZE,SIZE));a.paste(im.crop(box).resize(sz,Image.Resampling.LANCZOS),offset);return a
    front=finish(front);back=finish(back).transpose(Image.Transpose.FLIP_LEFT_RIGHT);marker=finish(marker).transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    iy,ix=np.nonzero(np.asarray(marker)>127); engraving=[np.mean(ix)/512,np.mean(iy)/512,.205,.048]
    al=np.asarray(front.getchannel('A'),float)/255
    assert label(al>.5)[1]==1, name+' silhouette disconnected'
    curve=max(contourpy.contour_generator(z=al).lines(.5),key=len)
    if not np.allclose(curve[0],curve[-1]):curve=np.vstack([curve,curve[0]])
    if np.sum(curve[:-1,0]*curve[1:,1]-curve[1:,0]*curve[:-1,1])<0:curve=curve[::-1]
    dense=sampled_curve(curve,4096)
    spacing=np.mean(np.linalg.norm(np.roll(dense,-1,axis=0)-dense,axis=1))
    dense=gaussian_filter1d(dense,1.0/spacing,axis=0,mode='wrap')
    points=sampled_curve(dense,320)
    # One physical boundary for the face bitmap and projected wall, including
    # the tiniest tuner corner. 4x rasterization anti-aliases that same curve.
    exact_alpha=Image.new('L',(SIZE*4,SIZE*4))
    ImageDraw.Draw(exact_alpha).polygon([(round(x*4),round(y*4)) for x,y in points],fill=255)
    exact_alpha=exact_alpha.resize((SIZE,SIZE),Image.Resampling.LANCZOS)
    front=fit_alpha(front,exact_alpha)
    back=fit_alpha(back,exact_alpha.transpose(Image.Transpose.FLIP_LEFT_RIGHT))
    base='materialless_badge_guitar_'+name
    front.save(OUT/(base+'.png'),optimize=True);back.save(OUT/(base+'_back.png'),optimize=True)
    assert np.array_equal(np.asarray(front.getchannel('A'))[:,::-1],np.asarray(back.getchannel('A')))
    print(name,'engraving',engraving,'bounds',front.getchannel('A').getbbox())
    return (points-256)/256,engraving

def main():
    chunks=[]
    for name,c in C.items():
        p,e=build(name,c);vals=[f'{v:.5f}f' for v in p.flatten()]
        chunks.append('    static final float[] '+name.upper()+' = {\n'+'\n'.join('        '+', '.join(vals[i:i+12])+',' for i in range(0,len(vals),12))+'\n    };\n')
        chunks.append('    static final float[] '+name.upper()+'_ENGRAVING = {'+', '.join(f'{v:.5f}f' for v in e)+'};\n')
    JAVA.write_text('package app.exteraless.badges;\n\n/** Original instrument face contours, clockwise in screen coordinates; rear engraving anchors are UVs. */\nfinal class CollectibleGuitarOutline {\n'+''.join(chunks)+'    private CollectibleGuitarOutline() {}\n}\n')
if __name__=='__main__':main()
