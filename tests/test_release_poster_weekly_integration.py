"""Offline publisher integration for the approved sequential studio series."""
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
from Tools.release_poster import monument_weekly as weekly
from Tools.release_poster import premium_holiday as premium
from Tools.release_poster import publish_release as poster
from Tools.release_poster import weekly_rotation as rotation
from Tools.release_poster.generate_banner import generate_banner

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "Tools" / "release_poster"
REPO = "https://github.com/bodyaga1/materialless"
ANCHOR = dict(id=504401088,published_at="2026-12-30T19:13:36Z",draft=False,prerelease=False)
STAMP = "2027-01-08T12:00:00Z"
FIRST = 600000000


def record(identity, stamp=STAMP, draft=False, prerelease=False):
    return dict(id=identity,published_at=stamp,draft=draft,prerelease=prerelease)


class WeeklyPublisherIntegrationTests(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name)
        self.apk = self.path / "materialless-test.apk"
        self.apk.write_bytes(b"offline release integration fixture")
        self.notes = self.path / "revisions-ru.md"
        self.notes.write_text("## 2.15.101 v9\n- Проверка исходного текста.\n", encoding="utf-8")
        self.digest = hashlib.sha256(self.apk.read_bytes()).hexdigest()
        self.version = "2.15.101 v9"
        self.history = self.path/"history.json"
        self.rows = [record(FIRST+i) for i in reversed(range(22))] + [
            record(FIRST+90,"2027-01-01T12:00:00Z"),
            record(FIRST+91,"2027-01-06T12:00:00Z"),
            record(FIRST+92,"2027-01-08T11:00:00Z",prerelease=True),
            record(FIRST+93,None,draft=True),
            record(FIRST-1,"2026-12-01T12:00:00Z"),
            dict(ANCHOR),
        ]
        self.history.write_text(json.dumps(self.rows),encoding="utf-8")
        self.argv = [
            "--apk",str(self.apk),"--sha256",self.digest,"--version",self.version,
            "--channel","stable","--release-url",REPO+"/releases/tag/v2.15.101",
            "--revisions",str(self.notes),"--dry-run",
        ]

    def args(self,stamp=STAMP,release_id=FIRST,options=(),include_history=True):
        argv=self.argv+list(options)
        if stamp is not None:argv.extend(["--published-at",stamp])
        if release_id is not None:argv.extend(["--release-id",str(release_id)])
        if include_history:argv.extend(["--release-history",str(self.history)])
        return argv

    def prepare(self,stamp=STAMP,release_id=FIRST,options=(),filename="release.png",include_history=True):
        args=poster.parser().parse_args(self.args(stamp,release_id,options,include_history))
        return poster.prepare_release(args,self.path/filename)

    def expected_weekly(self,index):
        output=self.path/"direct-weekly.png"
        weekly.generate_weekly_banner(self.version,"stable",output,*weekly.key_for_index(index),fallback_to_default=False)
        return output.read_bytes()

    def expected_plain(self,base=None,version=None,channel="stable"):
        output=self.path/"direct-plain.png"
        generate_banner(version or self.version,channel,output,base_path=base)
        return output.read_bytes()

    def test_all_22_releases_round_order_and_wrap_at_same_timestamp(self):
        plain=self.prepare(options=("--theme","standard"))
        captions=plain.photo_caption,plain.apk_caption
        observed=[]
        for i in range(22):
            with self.subTest(index=i):
                actual=self.prepare(release_id=FIRST+i)
                content=actual.banner.read_bytes()
                self.assertEqual(content,self.expected_weekly(i))
                self.assertEqual((actual.photo_caption,actual.apk_caption),captions)
                observed.append(hashlib.sha256(content).digest())
                with Image.open(actual.banner) as image:
                    self.assertEqual((image.format,image.size),("PNG",(1440,810)))
                    image.verify()
        self.assertEqual(len(set(observed[:21])),21)
        self.assertEqual(observed[0],observed[-1])

    def test_utc_timestamp_equivalence_and_tiebreak_not_weekday(self):
        rows=[dict(ANCHOR),record(FIRST+3,"2027-07-14T11:59:59Z"),
              record(FIRST+1,"2027-07-14T12:00:00Z"),
              record(FIRST+2,"2027-07-14T14:00:00+02:00")]
        self.history.write_text(json.dumps(rows))
        a=self.prepare("2027-07-14T12:00:00Z",FIRST+2,filename="utc.png").banner.read_bytes()
        b=self.prepare("2027-07-14T14:00:00+02:00",FIRST+2,filename="offset.png").banner.read_bytes()
        self.assertEqual(a,b);self.assertEqual(a,self.expected_weekly(2))
        self.assertEqual(self.prepare("2027-07-14T11:59:59Z",FIRST+3).banner.read_bytes(),self.expected_weekly(0))

    def test_explicit_standard_and_base_override_weekly_or_holiday(self):
        for stamp in (STAMP,"2027-12-29T00:00:00Z"):
            with self.subTest(stamp=stamp):
                actual=self.prepare(stamp,options=("--theme","standard"))
                self.assertEqual(actual.banner.read_bytes(),self.expected_plain())
                self.assertNotIn("❄️",actual.photo_caption)
        custom=self.path/"custom.png";Image.new("RGB",(900,550),"#201510").save(custom)
        actual=self.prepare("2027-12-31T12:00:00Z",options=("--theme","christmas","--base",str(custom)))
        self.assertEqual(actual.banner.read_bytes(),self.expected_plain(custom))
        self.assertNotIn("❄️",actual.photo_caption)

    def test_holidays_take_precedence_and_preserve_caption_flags(self):
        cases=(
            ("2027-12-29T00:00:00Z","new-year",True),
            ("2027-12-24T00:00:00Z","christmas",True),
            ("2027-02-06T12:00:00Z","lunar-new-year",False),
            ("2027-02-14T12:00:00Z","valentine",False),
            ("2027-03-08T12:00:00Z","spring",False),
            ("2027-04-01T12:00:00Z","april-fools",False),
            ("2027-05-02T12:00:00Z","easter",False),
            ("2027-10-31T12:00:00Z","halloween",False),
        )
        with patch.object(weekly,"generate_weekly_banner") as render, patch.object(rotation,"read_rotation_index") as select:
            for stamp,theme,seasonal in cases:
                with self.subTest(stamp=stamp):
                    actual=self.prepare(stamp,include_history=False)
                    expected=self.path/"direct-premium.png"
                    premium.generate_premium_banner(self.version,"stable",expected,theme)
                    self.assertEqual(actual.banner.read_bytes(),expected.read_bytes())
                    self.assertEqual("❄️" in actual.photo_caption,seasonal)
            render.assert_not_called();select.assert_not_called()

    def test_unverified_ordinary_date_never_rotates(self):
        with patch.object(poster,"resolve_theme",return_value="standard"),patch.object(weekly,"generate_weekly_banner") as render,patch.object(rotation,"read_rotation_index") as select:
            actual=self.prepare(stamp=None)
            render.assert_not_called();select.assert_not_called()
        self.assertEqual(actual.banner.read_bytes(),self.expected_plain())

    def test_missing_invalid_or_inconsistent_history_falls_back(self):
        self.history.unlink()
        for raw in (None,b"{bad json",b"[]",json.dumps(self.rows[:-1]).encode(),json.dumps(self.rows+[record(FIRST)]).encode()):
            if raw is not None:self.history.write_bytes(raw)
            with self.subTest(raw=raw),redirect_stderr(io.StringIO()) as errors:
                actual=self.prepare()
                self.assertEqual(actual.banner.read_bytes(),self.expected_plain())
                self.assertIn("weekly",errors.getvalue().lower())
                self.assertNotIn(str(self.history),errors.getvalue())
        self.history.write_text(json.dumps(self.rows))
        for stamp,identity,include in [("2027-01-08T12:00:01Z",FIRST,True),(STAMP,999,True),(STAMP,FIRST,False)]:
            with redirect_stderr(io.StringIO()):actual=self.prepare(stamp,identity,include_history=include)
            self.assertEqual(actual.banner.read_bytes(),self.expected_plain())

    def test_missing_and_corrupt_art_use_exact_original(self):
        art_dir=self.path/"missing-art";art_dir.mkdir();scene=weekly.artwork(*weekly.key_for_index(0))
        for corrupt in (False,True):
            if corrupt:(art_dir/scene.filename).write_bytes(b"corrupt image")
            with self.subTest(corrupt=corrupt),patch.object(weekly,"DEFAULT_ART",art_dir),redirect_stderr(io.StringIO()) as errors:
                actual=self.prepare()
                self.assertEqual(actual.banner.read_bytes(),self.expected_plain())
                self.assertIn("weekly",errors.getvalue().lower())
                self.assertNotIn(str(art_dir),errors.getvalue())

    def test_optional_renderer_failure_is_safe(self):
        with patch.object(weekly,"generate_weekly_banner",side_effect=RuntimeError("PRIVATE_SENTINEL")),redirect_stderr(io.StringIO()) as errors:
            result=self.prepare()
        self.assertEqual(result.banner.read_bytes(),self.expected_plain())
        self.assertIn("weekly",errors.getvalue().lower());self.assertNotIn("PRIVATE_SENTINEL",errors.getvalue())

    def test_invalid_generated_png_replaced_with_original(self):
        def invalid(version,channel,output,*args,**kwargs):Path(output).write_bytes(b"not a PNG")
        def wrong_size(version,channel,output,*args,**kwargs):Image.new("RGB",(1,1),"red").save(output,format="PNG")
        for fn in (invalid,wrong_size):
            with self.subTest(failure=fn.__name__),patch.object(weekly,"generate_weekly_banner",side_effect=fn),redirect_stderr(io.StringIO()) as errors:
                result=self.prepare()
            self.assertEqual(result.banner.read_bytes(),self.expected_plain())
            self.assertIn("weekly",errors.getvalue().lower())

    def test_output_must_not_overwrite_artwork_or_history(self):
        scene=weekly.artwork(*weekly.key_for_index(0));source=weekly.DEFAULT_ART/scene.filename
        for path in (source,self.history):
            before=hashlib.sha256(path.read_bytes()).digest()
            for options in ((),("--theme","standard")):
                args=poster.parser().parse_args(self.args(options=options))
                with self.assertRaises(poster.PosterError):poster.prepare_release(args,path)
                self.assertEqual(hashlib.sha256(path.read_bytes()).digest(),before)

    def test_beta_dry_run_does_not_rotate(self):
        version="2.15.101-beta.2"
        self.notes.write_text("## 2.15.101-beta.2\n- Beta fixture.\n",encoding="utf-8")
        options=("--channel","beta","--version",version,"--release-url",REPO+"/releases/tag/2.15.101-beta.2")
        with patch.object(rotation,"read_rotation_index") as select,patch.object(weekly,"generate_weekly_banner") as render:
            result=self.prepare(options=options)
            select.assert_not_called();render.assert_not_called()
        self.assertEqual(result.banner.read_bytes(),self.expected_plain(version=version,channel="beta"))

    def test_real_cli_dry_run_uses_ordered_snapshot(self):
        banner=self.path/"cli.png";argv=self.args(release_id=FIRST+9)
        proc=subprocess.run([sys.executable,str(ASSETS/"publish_release.py"),*argv,"--banner",str(banner)],capture_output=True,text=True,check=False,timeout=30)
        self.assertEqual(proc.returncode,0,proc.stderr)
        self.assertIn("Dry-run: no Telegram requests made.",proc.stdout)
        self.assertIn("Проверка исходного текста.",proc.stdout)
        self.assertEqual(banner.read_bytes(),self.expected_weekly(9))
