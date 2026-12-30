from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from PIL import Image,ImageChops
from Tools.release_poster import monument_weekly as m
class WeeklyCollectionTests(unittest.TestCase):
 def test_21_unique_scenes(self):
  scenes=[m.artwork(day,v) for day in range(7) for v in range(1,4)]
  self.assertEqual(len({s.filename for s in scenes}),21);self.assertEqual(len({s.name for s in scenes}),21);self.assertEqual([sum(s.family==f for s in scenes) for f in ('monument','intaglio','prism')],[14,4,3])
 def test_index_cycles_through_three_rounds(self):
  self.assertEqual([m.key_for_index(i) for i in range(22)],[(i%7,1+(i%21)//7) for i in range(22)])
 def test_bad_keys_are_rejected(self):
  for day,v in [(-1,1),(7,1),(True,1),(0,0),(0,4),(0,True),('monday',1)]:
   with self.subTest(day=day,v=v),self.assertRaises(ValueError):m.artwork(day,v)
 def test_asset_files_are_unique_images(self):
  hashes=set()
  for row in m.COLLECTION:
   for s in row:
    p=m.DEFAULT_ART/s.filename
    with Image.open(p) as im:self.assertEqual(im.size,(1440,810));self.assertEqual(im.format,'JPEG');im.verify()
    hashes.add(sha256(p.read_bytes()).digest())
  self.assertEqual(len(hashes),21)
 def test_text_fits_each_art_layout(self):
  with TemporaryDirectory() as td:
   for ver,ch in [('1.9.4 v1','stable'),('v1.12.10 v99','stable'),('1000.22222.33333 v9999','stable'),('1.9.4-beta.2','beta')]:
    for i in range(7):
     for v in range(1,4):
      with self.subTest(version=ver,day=i,variation=v):
       s=m.artwork(i,v);p=Path(td)/'out.png';m.generate_weekly_banner(ver,ch,p,i,v,fallback_to_default=False)
       with Image.open(p) as out,Image.open(m.DEFAULT_ART/s.filename) as base:
        self.assertEqual(out.format,'PNG');self.assertEqual(out.size,(1440,810));b=ImageChops.difference(out.convert('RGB'),base.convert('RGB')).getbbox();self.assertIsNotNone(b);x0,y0,x1,y1=b;l,t,r,bt=s.textbox;self.assertGreaterEqual(x0,l-4);self.assertGreaterEqual(y0,t-4);self.assertLessEqual(x1,r+4);self.assertLessEqual(y1,bt+4)
 def test_default_fallback_identical(self):
  with TemporaryDirectory() as td:
   p=Path(td)/'fallback.png';q=Path(td)/'reference.png'
   with self.assertWarns(RuntimeWarning):m.generate_weekly_banner('1.9.4 v1','stable',p,0,1,art_dir=Path(td))
   m.generate_banner('1.9.4 v1','stable',q);self.assertEqual(p.read_bytes(),q.read_bytes());self.assertEqual(sha256(m.DEFAULT_BASE.read_bytes()).hexdigest(),'30a0956266d40ee34027374a688626076147f314d778948a4165bb0711bea061')
 def test_artwork_overwrite_rejected(self):
  p=m.DEFAULT_ART/m.artwork(0,1).filename
  with self.assertRaises(ValueError):m.generate_weekly_banner('1.9.4 v1','stable',p,0,1)
 def test_bad_version_never_silently_falls_back(self):
  with TemporaryDirectory() as td,self.assertRaises(ValueError):m.generate_weekly_banner('hello','stable',Path(td)/'x.png',0,1,art_dir=Path(td))

 def test_corrupt_artwork_falls_back_but_strict_mode_fails(self):
  with TemporaryDirectory() as td:
   folder=Path(td);(folder/m.artwork(0,1).filename).write_bytes(b'not an image')
   p=folder/'fallback.png';q=folder/'reference.png'
   with self.assertWarns(RuntimeWarning):m.generate_weekly_banner('1.9.4 v1','stable',p,0,1,art_dir=folder)
   m.generate_banner('1.9.4 v1','stable',q);self.assertEqual(p.read_bytes(),q.read_bytes())
   with self.assertRaises((OSError,ValueError)):m.generate_weekly_banner('1.9.4 v1','stable',p,0,1,art_dir=folder,fallback_to_default=False)
 def test_same_artwork_index_renders_same_pixels(self):
  with TemporaryDirectory() as td:
   a,b=Path(td)/'a.png',Path(td)/'b.png';w,v=m.key_for_index(11)
   m.generate_weekly_banner('1.9.4 v1','stable',a,w,v,fallback_to_default=False)
   m.generate_weekly_banner('1.9.4 v1','stable',b,*m.key_for_index(11),fallback_to_default=False)
   self.assertEqual(a.read_bytes(),b.read_bytes())
