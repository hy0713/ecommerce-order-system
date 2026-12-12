import hashlib
from io import BytesIO
from pathlib import Path
import tarfile
import tempfile
import unittest
from unittest.mock import call, patch

import bundle
import run


class WebPortTest(unittest.TestCase):
    def test_default(self):
        with patch.object(run, "probe_port", return_value=5173) as probe:
            self.assertEqual(run.web_port(), 5173)
            probe.assert_called_once_with(5173)

    def test_windows_reserved(self):
        with patch.object(run, "probe_port", side_effect=[PermissionError(), 15173]) as probe:
            self.assertEqual(run.web_port(), 15173)
            self.assertEqual(probe.call_args_list, [call(5173), call(15173)])

    def test_both_ports_taken(self):
        with patch.object(run, "probe_port", side_effect=[OSError(), OSError(), 49199]) as probe:
            self.assertEqual(run.web_port(), 49199)
            probe.assert_called_with(0)


class ArchiveTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.archive = self.root / "test.tar.xz"
        with tarfile.open(self.archive, "w:xz") as tar:
            info = tarfile.TarInfo("app.jar")
            info.size = 3
            tar.addfile(info, BytesIO(b"abc"))
        self.expected = {"app.jar": hashlib.sha256(b"abc").hexdigest()}

    def test_verified(self):
        bundle.verify(self.archive, self.expected)

    def test_changed_missing_or_extra_jar(self):
        for expected in ({"app.jar": "bad"}, {**self.expected, "extra.jar": "missing"}, {}):
            with self.subTest(expected=expected), self.assertRaises(ValueError):
                bundle.verify(self.archive, expected)

    def test_failed_pack_keeps_previous_archive(self):
        output = self.root / "output" / "shop-backend.tar.xz"
        output.parent.mkdir()
        output.write_bytes(b"previous")
        with self.assertRaises(ValueError):
            bundle.pack(self.root)
        self.assertEqual(output.read_bytes(), b"previous")
