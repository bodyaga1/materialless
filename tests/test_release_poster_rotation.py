"""Pure ordered release-history rotation: no network or publication state."""
from datetime import datetime
from pathlib import Path
from tempfile import TemporaryDirectory
import json
import unittest
from Tools.release_poster import monument_weekly as weekly
from Tools.release_poster import weekly_rotation as rotation
from Tools.release_poster.seasonal_calendar import parse_published_at

ANCHOR = {"id": 504401088, "published_at": "2026-12-30T19:13:36Z", "draft": False, "prerelease": False}
STAMP = "2027-01-08T12:00:00Z"
FIRST = 600000000


def record(release_id, published_at=STAMP, draft=False, prerelease=False):
    return dict(id=release_id, published_at=published_at, draft=draft, prerelease=prerelease)


def history():
    # The 22 eligible releases are all on ONE Friday at the same instant;
    # ordering is by numeric release ID, not weekday or input order.
    return [record(FIRST+i) for i in reversed(range(22))] + [
        record(FIRST+90,"2027-01-01T12:00:00Z"),  # New Year, does not consume an index.
        record(FIRST+91,"2027-01-06T12:00:00Z"),  # Christmas, does not consume an index.
        record(FIRST+92,"2027-01-08T11:00:00Z",prerelease=True),
        record(FIRST+93,None,draft=True),
        record(FIRST-1,"2026-12-01T12:00:00Z"),  # Before anchor.
        dict(ANCHOR),
    ]


class RotationTests(unittest.TestCase):
    def test_rounds_then_loop_even_on_the_same_weekday(self):
        data=history()
        for i in range(22):
            with self.subTest(i=i):
                index=rotation.rotation_index(data,FIRST+i,parse_published_at(STAMP))
                self.assertEqual(index,i%21)
                self.assertEqual(weekly.key_for_index(index),(i%7,1+(i%21)//7))
        self.assertEqual(weekly.key_for_index(0),weekly.key_for_index(21))

    def test_timestamps_are_normalized_and_sorted_before_id(self):
        data=[dict(ANCHOR),record(FIRST+3,"2027-07-14T11:59:59Z"),
              record(FIRST+1,"2027-07-14T12:00:00Z"),
              record(FIRST+2,"2027-07-14T14:00:00+02:00")]
        self.assertEqual(rotation.rotation_index(data,FIRST+3,parse_published_at("2027-07-14T11:59:59Z")),0)
        self.assertEqual(rotation.rotation_index(data,FIRST+1,parse_published_at("2027-07-14T12:00:00Z")),1)
        self.assertEqual(rotation.rotation_index(data,FIRST+2,parse_published_at("2027-07-14T12:00:00Z")),2)

    def test_anchor_current_and_malformed_history_rejected(self):
        base=[dict(ANCHOR),record(FIRST)]
        cases=(
            (base[1:],FIRST,STAMP),
            ([dict(ANCHOR,published_at="2026-12-30T19:13:35Z"),record(FIRST)],FIRST,STAMP),
            ([dict(ANCHOR,draft=True),record(FIRST)],FIRST,STAMP),
            (base,999,STAMP),
            (base,FIRST,"2027-01-08T12:00:01Z"),
            ([dict(ANCHOR),record(FIRST,prerelease=True)],FIRST,STAMP),
            ([dict(ANCHOR),record(FIRST,draft=True)],FIRST,STAMP),
            (base+[record(FIRST)],FIRST,STAMP),
            (base+[record(FIRST+1,"2027-02-30T00:00:00Z")],FIRST,STAMP),
            (base+[record(FIRST+1,None)],FIRST,STAMP),
            (base+[record(FIRST+1,draft="false")],FIRST,STAMP),
            (base+[record(True)],FIRST,STAMP),
            (base+[dict(record(FIRST+1),unexpected="metadata")],FIRST,STAMP),
            (base,ANCHOR["id"],ANCHOR["published_at"]),
            ([dict(ANCHOR),record(FIRST,"2027-01-06T12:00:00Z")],FIRST,"2027-01-06T12:00:00Z"),
        )
        for rows,release_id,stamp in cases:
            with self.subTest(rows=rows,release_id=release_id),self.assertRaises(ValueError):
                rotation.rotation_index(rows,release_id,parse_published_at(stamp))
        for malformed in (None, {}, ["not a record"]):
            with self.assertRaises(ValueError):rotation.rotation_index(malformed,FIRST,parse_published_at(STAMP))
        with self.assertRaises(ValueError):rotation.rotation_index(base,FIRST,datetime(2027,1,8,12))

    def test_history_file_rejects_bad_json_and_duplicate_object_keys(self):
        with TemporaryDirectory() as td:
            path=Path(td)/"history.json"
            for invalid in (b"not json",b"\xff",b'[{"id":1,"id":2}]',b"[]"):
                path.write_bytes(invalid)
                with self.assertRaises(ValueError):rotation.read_rotation_index(path,FIRST,parse_published_at(STAMP))
            path.write_text(json.dumps(history()),encoding="utf-8")
            self.assertEqual(rotation.read_rotation_index(path,FIRST+21,parse_published_at(STAMP)),0)

    def test_nonregular_history_never_opened(self):
        import os
        from unittest.mock import patch
        with TemporaryDirectory() as td:
            paths=[Path(td)]
            if hasattr(os,"mkfifo"):
                fifo=Path(td)/"history.fifo"
                os.mkfifo(fifo)
                paths.append(fifo)
            for path in paths:
                with self.subTest(path=path.name),patch.object(Path,"open",side_effect=AssertionError("nonregular file opened")):
                    with self.assertRaises(ValueError):
                        rotation.read_rotation_index(path,FIRST,parse_published_at(STAMP))

    def test_explicit_group_selection_validates_index(self):
        for invalid in (-1,True,"1",None):
            with self.assertRaises(ValueError):weekly.key_for_index(invalid)
