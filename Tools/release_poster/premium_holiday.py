"""Standalone premium holiday preview renderer (does not publish or select dates)."""
from __future__ import annotations
import argparse
from dataclasses import dataclass
from pathlib import Path
from PIL import Image, ImageDraw
if __package__:
    from .generate_banner import VERSION, THEMES, _asset, _fit_font, _draw_ink, split_version
else:
    from generate_banner import VERSION, THEMES, _asset, _fit_font, _draw_ink, split_version

ASSET_DIR=Path(__file__).resolve().parent
DEFAULT_ART=ASSET_DIR/'premium_holiday_art'
W,H,S=1440,810,2

@dataclass(frozen=True)
class Artwork:
    key:str
    text_side:str
    background:str
    family:str='monument'
    light:bool=False
    align:str='left'
    @property
    def filename(self):return f'premium-{self.key}.jpg'
    @property
    def textbox(self):return (90,90,680,737) if self.text_side=='left' else (748,90,1355,737)

HOLIDAYS={
    'new-year':Artwork('new-year','left','#1B110D'),
    'valentine':Artwork('valentine','right','#25131A',align='right'),
    'halloween':Artwork('halloween','left','#201522'),
    'christmas':Artwork('christmas','right','#EFE3CB',light=True),
    'lunar-new-year':Artwork('lunar-new-year','left','#2C1011'),
    'spring':Artwork('spring','right','#F0E7D7',family='intaglio',light=True),
    'april-fools':Artwork('april-fools','right','#16202B',align='right'),
    'easter':Artwork('easter','left','#EEE8DA',light=True),
}

def _paint(draw,scene,number,badge,eyebrow,channel,bold_path,extra_path):
    x0,y0,x1,y1=scene.textbox;left,right=x0*S,x1*S;width=right-left;align_right=scene.align=='right'
    ink='#2B1A12' if scene.light else '#FCE2BA';secondary='#674D37' if scene.light else '#D6AF80';rule='#947052' if scene.light else '#B4885D'
    def text(value,path,max_size,center_y,max_height,color):
        font,box=_fit_font(draw,value,path,max_size*S,width,max_height*S);iw=box[2]-box[0];ih=box[3]-box[1]
        _draw_ink(draw,value,font,box,right-iw if align_right else left,center_y*S-ih/2,color)
    text('materialless',bold_path,65,136,68,ink)
    if align_right:draw.line(((right-83*S,218*S),(right,218*S)),fill=rule,width=2*S)
    else:draw.line(((left,218*S),(left+(width if scene.family=='intaglio' else 83*S),218*S)),fill=rule,width=2*S)
    text(eyebrow,bold_path,27,257,38,secondary);text(number,extra_path,230,426,206,ink)
    font,bbox=_fit_font(draw,badge,bold_path,37*S,width-54*S,46*S);bw,bh=bbox[2]-bbox[0],bbox[3]-bbox[1];ph=70*S;pw=bw+54*S;py=654*S;px=right-pw if align_right else left
    if channel=='beta':fill,fg,outline='#8FA8C8','#211510',None
    elif scene.family=='prism' and not scene.light:fill,fg,outline=None,ink,'#E1B786'
    elif scene.light:fill,fg,outline='#2B1A12','#FCE2BA',None
    else:fill,fg,outline='#CEA06C','#211510',None
    draw.rounded_rectangle((px,py,px+pw,py+ph),radius=ph//2,fill=fill,outline=outline,width=2*S)
    _draw_ink(draw,badge,font,bbox,px+27*S,py+(ph-bh)/2,fg)

def generate_premium_banner(version:str,channel:str,output:Path|str,theme:str,*,art_dir:Path|str|None=None,bold_path=None,extra_bold_path=None)->Path:
    number,badge=split_version(version,channel);channel=channel.strip().lower()
    if theme not in HOLIDAYS:raise ValueError('Unknown premium holiday theme')
    scene=HOLIDAYS[theme]
    art_dir=Path(art_dir) if art_dir is not None else DEFAULT_ART
    source=art_dir/scene.filename;output=Path(output)
    protected=[*ASSET_DIR.glob('banner_*.png'),
               *(directory/art.filename for art in HOLIDAYS.values() for directory in (art_dir,DEFAULT_ART))]
    if any(output.resolve()==item.resolve() for item in protected):
        raise ValueError('Output must not overwrite artwork or original template')
    with Image.open(source) as incoming:
        if incoming.size!=(W,H) or incoming.format!='JPEG':raise ValueError('Unexpected premium holiday artwork size or format')
        base=incoming.convert('RGBA')
    bold_path=_asset(bold_path,'PlusJakartaSans-Bold.ttf')
    extra_bold_path=_asset(extra_bold_path,'PlusJakartaSans-ExtraBold.ttf')
    revision=VERSION.fullmatch(version.strip())['revision']
    eyebrow=f'RELEASE · REV {revision[2:]}' if revision else 'NEW RELEASE'
    overlay=Image.new('RGBA',(W*S,H*S))
    _paint(ImageDraw.Draw(overlay),scene,number,badge,eyebrow,channel,bold_path,extra_bold_path)
    poster=Image.alpha_composite(base,overlay.resize((W,H),Image.Resampling.LANCZOS))
    output.parent.mkdir(parents=True,exist_ok=True)
    poster.convert('RGB').save(output,format='PNG')
    return output

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--version',required=True)
    parser.add_argument('--channel',choices=THEMES)
    parser.add_argument('--theme',required=True,choices=HOLIDAYS)
    parser.add_argument('--output',required=True,type=Path)
    parser.add_argument('--art-dir',type=Path)
    args=parser.parse_args()
    try:
        _,badge=split_version(args.version,args.channel)
        channel=args.channel or ('beta' if badge.startswith('BETA') else 'stable')
        generate_premium_banner(args.version,channel,args.output,args.theme,art_dir=args.art_dir)
    except (OSError,ValueError) as error:parser.exit(1,f'Premium holiday banner rendering failed: {error}\n')

if __name__=='__main__':main()
