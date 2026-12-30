"""Offline renderer for the 21 approved studio release artworks."""
from __future__ import annotations
import argparse
import warnings
from dataclasses import dataclass
from pathlib import Path
from PIL import Image,ImageDraw
if __package__:
    from .generate_banner import VERSION,THEMES,_asset,_fit_font,_draw_ink,split_version,generate_banner
else:
    from generate_banner import VERSION,THEMES,_asset,_fit_font,_draw_ink,split_version,generate_banner
ASSET_DIR=Path(__file__).resolve().parent
DEFAULT_ART=ASSET_DIR/'weekly_art'
DEFAULT_BASE=ASSET_DIR/'banner_base.png'
W,H,S=1440,810,2
@dataclass(frozen=True)
class Artwork:
    key:str
    name:str
    family:str
    text_side:str
    light:bool=False
    align:str='left'
    @property
    def filename(self):return f'{self.key}-{self.name.lower().replace(" ","-")}.jpg'
    @property
    def textbox(self):return (90,90,680,737) if self.text_side=='left' else (748,90,1355,737)
COLLECTION=(
 (Artwork('mon01','Monument','monument','left'),Artwork('mon02','Inclinata','monument','right',True),Artwork('mon03','Intaglio','intaglio','right',True)),
 (Artwork('tue01','Bridge','monument','left'),Artwork('tue02','Aperture','monument','right',False,'right'),Artwork('tue03','Prism','prism','right',False,'right')),
 (Artwork('wed01','Crescent','monument','left'),Artwork('wed02','Fold','monument','right',True),Artwork('wed03','Letterpress','intaglio','left',True)),
 (Artwork('thu01','Tower','monument','left'),Artwork('thu02','Eclipse','monument','right',False,'right'),Artwork('thu03','Vitra','prism','left')),
 (Artwork('fri01','Hearth','monument','left'),Artwork('fri02','Pinnacle','monument','right',True),Artwork('fri03','Strata','intaglio','right',True)),
 (Artwork('sat01','Gallery','monument','left'),Artwork('sat02','Portal','monument','right',False,'right'),Artwork('sat03','Optics','prism','right',False,'right')),
 (Artwork('sun01','Horizon','monument','left',True),Artwork('sun02','Solo','monument','right',False,'right'),Artwork('sun03','Folio','intaglio','left',True)),
)
def artwork(group:int,variation:int)->Artwork:
    if type(group) is not int or not 0<=group<=6:raise ValueError('artwork group must be 0..6')
    if type(variation) is not int or not 1<=variation<=3:raise ValueError('variation must be 1..3')
    return COLLECTION[group][variation-1]
def key_for_index(index: int) -> tuple[int, int]:
    """Round 1, all seven art groups; then round 2, then round 3, then repeat."""
    if type(index) is not int or index < 0:
        raise ValueError("artwork index must be a non-negative integer")
    index %= 21
    return index % 7, 1 + index // 7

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

def generate_weekly_banner(version:str,channel:str,output:Path|str,group:int,variation:int,*,art_dir:Path|str|None=None,bold_path:Path|str|None=None,extra_bold_path:Path|str|None=None,fallback_to_default:bool=True)->Path:
    """Render exact measured release text over curated artwork, with original fallback."""
    number,badge=split_version(version,channel);channel=channel.strip().lower();scene=artwork(group,variation)
    selected_dir=Path(art_dir) if art_dir is not None else DEFAULT_ART;source=selected_dir/scene.filename;output=Path(output);resolved=output.resolve()
    if resolved==DEFAULT_BASE.resolve() or any(resolved==(directory/a.filename).resolve() for row in COLLECTION for a in row for directory in (selected_dir,DEFAULT_ART)):
        raise ValueError('Output must not overwrite artwork or original template')
    bold_path=_asset(bold_path,'PlusJakartaSans-Bold.ttf');extra_bold_path=_asset(extra_bold_path,'PlusJakartaSans-ExtraBold.ttf')
    try:
        with Image.open(source) as incoming:
            if incoming.size!=(W,H) or incoming.format!='JPEG':raise ValueError('unexpected artwork size or format')
            base=incoming.convert('RGBA')
    except (OSError,ValueError):
        if not fallback_to_default:raise
        warnings.warn(f'Weekly artwork {scene.key} unavailable; using original template.',RuntimeWarning,stacklevel=2)
        return generate_banner(version,channel,output,base_path=DEFAULT_BASE,bold_path=bold_path,extra_bold_path=extra_bold_path)
    revision=VERSION.fullmatch(version.strip())['revision'];eyebrow=f'RELEASE · REV {revision[2:]}' if revision else 'NEW RELEASE'
    overlay=Image.new('RGBA',(W*S,H*S));_paint(ImageDraw.Draw(overlay),scene,number,badge,eyebrow,channel,bold_path,extra_bold_path)
    poster=Image.alpha_composite(base,overlay.resize((W,H),Image.Resampling.LANCZOS));output.parent.mkdir(parents=True,exist_ok=True);poster.convert('RGB').save(output,format='PNG');return output

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--channel", choices=THEMES)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--index", type=int, help="Manual artwork index (wraps after 21)")
    parser.add_argument("--group", type=int, choices=range(7), help="Manual artwork group, 0..6")
    parser.add_argument("--variation", type=int, choices=range(1,4), help="Manual round, 1..3")
    parser.add_argument("--strict-artwork", action="store_true")
    args = parser.parse_args()
    try:
        if args.index is not None and (args.group is not None or args.variation is not None):
            raise ValueError("Use --index or both --group and --variation, not both")
        if args.index is not None:
            group, variation = key_for_index(args.index)
        elif args.group is not None and args.variation is not None:
            group, variation = args.group, args.variation
        else:
            raise ValueError("Specify --index or both --group and --variation")
        _, badge = split_version(args.version, args.channel)
        channel = args.channel or ("beta" if badge.startswith("BETA") else "stable")
        generate_weekly_banner(args.version, channel, args.output, group, variation,
                               fallback_to_default=not args.strict_artwork)
    except (OSError, ValueError) as error:
        parser.exit(1, f"Weekly banner generation failed: {error}\n")


if __name__ == "__main__":
    main()
