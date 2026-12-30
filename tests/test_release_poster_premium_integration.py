"""Offline selected artwork integration: seasonal precedence, safe fallback and stable rotation."""
from contextlib import redirect_stderr
import hashlib
import io
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from PIL import Image
from Tools.release_poster import premium_holiday as premium
from Tools.release_poster import monument_weekly as weekly
from Tools.release_poster import weekly_rotation as rotation
from Tools.release_poster import publish_release as poster
from Tools.release_poster.generate_banner import generate_banner
from Tools.release_poster.seasonal_calendar import THEME_TEMPLATES

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "Tools" / "release_poster"
REPO = "https://github.com/bodyaga1/materialless"

HOLIDAY_CASES = (
    ("new-year","2027-12-29T00:00:00Z",True),
    ("christmas","2027-12-24T00:00:00Z",True),
    ("lunar-new-year","2027-02-06T12:00:00Z",False),
    ("valentine","2027-02-14T12:00:00Z",False),
    ("spring","2027-03-08T12:00:00Z",False),
    ("april-fools","2027-04-01T12:00:00Z",False),
    ("easter","2027-05-02T12:00:00Z",False),
    ("halloween","2027-10-31T12:00:00Z",False),
)

OLD_ASSET_SHA256 = {
    "banner_april_fools.png":"235a7d03f7ae284efd6ab383ab34275606a04b73da2cf583db8ef4bdddead314",
    "banner_base.png":"30a0956266d40ee34027374a688626076147f314d778948a4165bb0711bea061",
    "banner_christmas.png":"4ca2c43b2400f578f35333a3fd839e988b2fcbe9948f62055daaee237c1c8504",
    "banner_easter.png":"ed14758e2f6be1f6fa6899fc7825c45534309daee6797a3a8a2facfa3d17f417",
    "banner_halloween.png":"dbe14b82c05451a844c553f8aa1410c17268d4410f114dfa0d52bdc7f12ddf44",
    "banner_lunar_new_year.png":"7502a52332b01d41436898ae39288e5c86c12587022a6f829d66e329708df459",
    "banner_new_year.png":"6befd136d5d078d8f8fdab41ce5ab3abea322a1323123c67250099cbf0fe4a73",
    "banner_spring.png":"5191599cb7db5d2322e63b8c27b4fcf91fd122cf74bbcf430b4f675dc45a8db5",
    "banner_valentine.png":"5cae980af47e82e9b6574de03b023df645f630b4cbf01768277de60c3dd269c2",
}

class PremiumPublisherIntegrationTest(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name)
        self.apk = self.path / "sample.apk"
        self.apk.write_bytes(b"synthetic release fixture, never sent")
        self.notes = self.path / "revisions-ru.md"
        self.notes.write_text("## 2.15.101 v9\n- Проверка исходного текста.\n",encoding="utf-8")
        self.version = "2.15.101 v9"
        self.argv = [
            "--apk",str(self.apk),"--sha256",hashlib.sha256(self.apk.read_bytes()).hexdigest(),
            "--version",self.version,"--channel","stable",
            "--release-url",REPO+"/releases/tag/v2.15.101",
            "--revisions",str(self.notes),"--dry-run",
        ]

    def prepare(self, stamp, *options, output=None):
        args = poster.parser().parse_args(self.argv+["--published-at",stamp]+list(options))
        return poster.prepare_release(args, output or self.path/"release.png")

    def expected_old(self, theme):
        path = self.path/"old.png"
        generate_banner(self.version,"stable",path,base_path=ASSETS/THEME_TEMPLATES[theme])
        return path.read_bytes()

    def expected_premium(self, theme):
        path = self.path/"premium.png"
        premium.generate_premium_banner(self.version,"stable",path,theme)
        return path.read_bytes()

    def expected_weekly(self, index):
        path = self.path/"ordinary.png"
        weekly.generate_weekly_banner(self.version,"stable",path,*weekly.key_for_index(index),fallback_to_default=False)
        return path.read_bytes()

    def test_calendar_selects_exact_premium_and_does_not_consume_queue(self):
        with patch.object(rotation,"read_rotation_index") as select,patch.object(weekly,"generate_weekly_banner") as ordinary:
            for theme, stamp, snowflake in HOLIDAY_CASES:
                with self.subTest(theme=theme):
                    actual = self.prepare(stamp)
                    self.assertEqual(actual.banner.read_bytes(),self.expected_premium(theme))
                    self.assertEqual("❄️" in actual.photo_caption,snowflake)
                    self.assertIn("Проверка исходного текста.",actual.photo_caption)
                    with Image.open(actual.banner) as image:
                        self.assertEqual((image.format,image.size),("PNG",(1440,810)))
                        image.verify()
            select.assert_not_called();ordinary.assert_not_called()

    def test_explicit_holiday_and_standard_and_base_priority(self):
        actual=self.prepare("2027-07-14T12:00:00Z","--theme","easter")
        self.assertEqual(actual.banner.read_bytes(),self.expected_premium("easter"))
        with patch.object(premium,"generate_premium_banner") as render,patch.object(rotation,"read_rotation_index") as select:
            standard=self.prepare("2027-12-24T00:00:00Z","--theme","standard")
            self.assertEqual(standard.banner.read_bytes(),self.expected_old("standard"))
            self.assertNotIn("❄️",standard.photo_caption)
            selected=self.prepare("2027-12-24T00:00:00Z","--base",str(ASSETS/"banner_easter.png"))
            self.assertEqual(selected.banner.read_bytes(),self.expected_old("easter"))
            self.assertNotIn("❄️",selected.photo_caption)
            render.assert_not_called();select.assert_not_called()

    def test_missing_and_corrupt_premium_use_exact_previous_seasonal_and_caption(self):
        bad_dir=self.path/"private-path";bad_dir.mkdir()
        for theme,stamp,snowflake in HOLIDAY_CASES:
            expected=self.prepare(stamp)
            captions=(expected.photo_caption,expected.apk_caption)
            for corrupt in (False,True):
                source=bad_dir/premium.HOLIDAYS[theme].filename
                source.unlink(missing_ok=True)
                if corrupt:source.write_bytes(b"not a JPEG")
                with self.subTest(theme=theme,corrupt=corrupt),patch.object(premium,"DEFAULT_ART",bad_dir),redirect_stderr(io.StringIO()) as errors,patch.object(rotation,"read_rotation_index") as select:
                    actual=self.prepare(stamp)
                    self.assertEqual(actual.banner.read_bytes(),self.expected_old(theme))
                    self.assertEqual((actual.photo_caption,actual.apk_caption),captions)
                    self.assertIn("seasonal artwork",errors.getvalue().lower())
                    self.assertNotIn(str(bad_dir),errors.getvalue())
                    select.assert_not_called()

    def test_invalid_or_failed_generated_art_replaced_with_exact_previous(self):
        def torn(version,channel,output,*args,**kwargs):Path(output).write_bytes(b"invalid PNG")
        def wrong_format(version,channel,output,*args,**kwargs):Image.new("RGB",(1440,810),"red").save(output,format="JPEG")
        def wrong_size(version,channel,output,*args,**kwargs):Image.new("RGB",(1,1),"red").save(output,format="PNG")
        def invalid_pixels(version,channel,output,*args,**kwargs):
            # A correct PNG chunk CRC is not enough: verify() can pass while
            # the IDAT zlib stream cannot be decoded into any pixels.
            import struct,zlib
            Image.new("RGB",(1440,810),"red").save(output,format="PNG")
            blob=bytearray(Path(output).read_bytes());pos=8
            while pos<len(blob):
                length=struct.unpack_from(">I",blob,pos)[0];kind=bytes(blob[pos+4:pos+8])
                if kind==b"IDAT":
                    start=pos+8;blob[start:start+length]=b"\x00"*length
                    struct.pack_into(">I",blob,start+length,zlib.crc32(kind+blob[start:start+length]))
                    break
                pos+=length+12
            Path(output).write_bytes(blob)
            with Image.open(output) as image:image.verify()
        def failed(*args,**kwargs):raise OSError("PRIVATE_SENTINEL/MUST_NOT_PRINT")
        def invalid(*args,**kwargs):raise ValueError("PRIVATE_SENTINEL/MUST_NOT_PRINT")
        for fn in (torn,wrong_format,wrong_size,invalid_pixels,failed,invalid):
            with self.subTest(failure=fn.__name__),patch.object(premium,"generate_premium_banner",side_effect=fn),redirect_stderr(io.StringIO()) as errors:
                actual=self.prepare("2027-12-24T00:00:00Z")
                self.assertEqual(actual.banner.read_bytes(),self.expected_old("christmas"))
                self.assertIn("❄️",actual.photo_caption)
                self.assertIn("seasonal artwork",errors.getvalue().lower())
                self.assertNotIn("PRIVATE_SENTINEL",errors.getvalue())

    def test_holiday_does_not_change_ordinary_rotation_ordinal(self):
        history=self.path/"history.json"
        def record(identity,stamp):
            return dict(id=identity,published_at=stamp,draft=False,prerelease=False)
        records=[
            record(rotation.ANCHOR_RELEASE_ID,rotation.ANCHOR_PUBLISHED_AT),
            record(600001,"2027-02-10T18:00:00Z"),
            record(600002,"2027-02-14T18:00:00Z"),
            record(600003,"2027-02-18T18:00:00Z"),
        ]
        history.write_text(json.dumps(list(reversed(records))),encoding="utf-8")
        for identity,stamp,expected in [(600001,records[1]["published_at"],0),(600003,records[3]["published_at"],1)]:
            actual=self.prepare(stamp,"--release-id",str(identity),"--release-history",str(history))
            self.assertEqual(actual.banner.read_bytes(),self.expected_weekly(expected))
        festive=self.prepare(records[2]["published_at"],"--release-id","600002","--release-history",str(history))
        self.assertEqual(festive.banner.read_bytes(),self.expected_premium("valentine"))
        last=self.prepare(records[3]["published_at"],"--release-id","600003","--release-history",str(history))
        self.assertEqual(last.banner.read_bytes(),self.expected_weekly(1))

    def test_old_templates_and_premium_artwork_cannot_be_overwritten(self):
        for name,expected in OLD_ASSET_SHA256.items():
            self.assertEqual(hashlib.sha256((ASSETS/name).read_bytes()).hexdigest(),expected)
        paths=[premium.DEFAULT_ART/premium.HOLIDAYS["easter"].filename,
               ASSETS/"banner_valentine.png"]
        for path in paths:
            before=path.read_bytes()
            for options in ((),("--theme","standard"),("--base",str(ASSETS/"banner_base.png"))):
                with self.subTest(path=path.name,options=options),self.assertRaises(poster.PosterError):
                    self.prepare("2027-12-24T00:00:00Z",*options,output=path)
                self.assertEqual(path.read_bytes(),before)
        newpath=premium.DEFAULT_ART/"must-not-write.png"
        with self.assertRaises(poster.PosterError):
            self.prepare("2027-12-24T00:00:00Z",output=newpath)
        self.assertFalse(newpath.exists())

    def test_actual_cli_dry_run_uses_premium_and_valid_html(self):
        output=self.path/"cli.png"
        proc=subprocess.run([sys.executable,str(ASSETS/"publish_release.py"),*self.argv,
            "--published-at","2027-12-24T00:00:00Z","--banner",str(output)],
            text=True,capture_output=True,check=False,timeout=30)
        self.assertEqual(proc.returncode,0,proc.stderr)
        self.assertIn("Dry-run: no Telegram requests made.",proc.stdout)
        self.assertIn("Проверка исходного текста.",proc.stdout)
        self.assertEqual(output.read_bytes(),self.expected_premium("christmas"))
        photo,document=proc.stdout.split("Photo caption:\n")[1].split("\nAPK caption:\n")
        from Tools.release_poster.captions import validate_caption
        validate_caption(photo.strip());validate_caption(document.strip())

if __name__=="__main__":unittest.main()
