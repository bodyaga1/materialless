"""Offline geometry, typography, artwork preservation and contrast checks."""
import hashlib
import tempfile
import unittest
from pathlib import Path
from PIL import Image, ImageChops

from Tools.release_poster.premium_holiday import HOLIDAYS, DEFAULT_ART, ASSET_DIR, generate_premium_banner

APPROVED_ASSETS = {
    'new-year': '2708703dc7f4bfb0e16704ab277b96d610eeb23e41c0dbc9fee7757dfcef9ddb',
    'valentine': '389ecf4feed1e6bd0051446de2c62b0f061fddbc940c13e8d067c55b9d7a1770',
    'halloween': '1225f886e580c83dd15de7170dbfed776e944d8c69b724707d075c3403761e8e',
}

def luminance(rgb):
    values=[v/255 for v in rgb]
    linear=[v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4 for v in values]
    return sum(a*b for a,b in zip((.2126,.7152,.0722),linear))

def contrast(a,b):
    hi,lo=sorted((luminance(a),luminance(b)),reverse=True)
    return (hi+.05)/(lo+.05)

class HolidayArtTest(unittest.TestCase):
    def test_artwork_and_dynamic_release_text(self):
        self.assertEqual(len(HOLIDAYS),8)
        for theme,scene in HOLIDAYS.items():
            with self.subTest(theme=theme), tempfile.TemporaryDirectory() as d:
                source=DEFAULT_ART/scene.filename
                with Image.open(source) as incoming:
                    self.assertEqual(incoming.format,'JPEG')
                    self.assertEqual(incoming.size,(1440,810))
                    base=incoming.convert('RGB')
                for i,(version,channel) in enumerate([('1.9.4 v1','stable'),('21.230.999 v99','stable'),('1.12.10-beta.23','beta')]):
                    out=Path(d)/f'{i}.png'
                    generate_premium_banner(version,channel,out,theme)
                    with Image.open(out) as rendered:
                        self.assertEqual(rendered.format,'PNG')
                        self.assertEqual(rendered.size,(1440,810))
                        self.assertLess(out.stat().st_size,10*1024*1024)
                        result=rendered.convert('RGB')
                        opposite=(720,0,1440,810) if scene.text_side=='left' else (0,0,720,810)
                        self.assertIsNone(ImageChops.difference(result.crop(opposite),base.crop(opposite)).getbbox())
                        delta=ImageChops.difference(result,base).getbbox()
                        if scene.text_side=='left':self.assertLess(delta[2],720)
                        else:self.assertGreater(delta[0],720)
                        # Actual solid ink pixels in heading/version, excluding badge fill.
                        bounds=(0,70,720,590) if scene.text_side=='left' else (720,70,1440,590)
                        title,secondary=((43,26,18),(103,77,55)) if scene.light else ((252,226,186),(214,175,128))
                        for ink in (title,secondary):
                            values=[contrast(pixel,bg) for pixel,bg in zip(result.crop(bounds).get_flattened_data(),base.crop(bounds).get_flattened_data())
                                    if max(abs(a-b) for a,b in zip(pixel,ink))<=3 and pixel!=bg]
                            self.assertGreater(len(values),100,[theme,version,ink])
                            self.assertGreaterEqual(min(values),4.5,[theme,version,ink,min(values)])
                        badge_fill,badge_ink=((143,168,200),(33,21,16)) if channel=='beta' else (
                            ((43,26,18),(252,226,186)) if scene.light else ((206,160,108),(33,21,16)))
                        self.assertGreaterEqual(contrast(badge_fill,badge_ink),4.5)
                        badge_bounds=(0,620,720,760) if scene.text_side=='left' else (720,620,1440,760)
                        pixels=result.crop(badge_bounds).getcolors(720*140)
                        self.assertIn(badge_fill,{color for _,color in pixels})
                        self.assertIn(badge_ink,{color for _,color in pixels})

    def test_protect_artwork_and_original_template(self):
        original=ASSET_DIR/'banner_base.png'
        self.assertEqual(hashlib.sha256(original.read_bytes()).hexdigest(),'30a0956266d40ee34027374a688626076147f314d778948a4165bb0711bea061')
        for theme,scene in HOLIDAYS.items():
            if theme in APPROVED_ASSETS:
                self.assertEqual(hashlib.sha256((DEFAULT_ART/scene.filename).read_bytes()).hexdigest(),APPROVED_ASSETS[theme])
            with self.assertRaises(ValueError):
                generate_premium_banner('1.9.4 v1','stable',DEFAULT_ART/scene.filename,theme)
        with self.assertRaises(ValueError):
            generate_premium_banner('1.9.4 v1','stable',original,'new-year')
        with self.assertRaises(ValueError):
            generate_premium_banner('1.9.4 v1','stable',DEFAULT_ART/HOLIDAYS['valentine'].filename,'new-year')

if __name__=='__main__':unittest.main()
