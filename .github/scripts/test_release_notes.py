"""python -m unittest discover -s .github/scripts"""
import importlib.util
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("notes", HERE / "release-notes.py")
notes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(notes)

COMMON = "[a]({{APK}}) {{APK_MB}} [b]({{APK_OLD}}) {{APK_OLD_MB}}\n## Что умеет\n- x\n\n## Что нового\n{{NEWS}}\n{{UNCHECKED}}{{NEWS_EN}}{{UNCHECKED_EN}}"
OWN = "<!-- for us -->\n<!-- NEWS -->\n- n\n<!-- UNCHECKED -->\nu\n<!-- NEWS_EN -->\nne\n<!-- UNCHECKED_EN -->\nue\n"


class ReleaseNotes(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.files = [self.file("SantaMonicaRadio-0.7.0-829.apk"), self.file("SantaMonicaRadio-0.7.0-829-old-phones.apk"), self.file("SHA256SUMS.txt")]

    def file(self, name):
        path = Path(self.dir.name) / name
        path.write_bytes(b"x" * 1_600_000)
        return path

    def fails(self, what, **over):
        args = {"tag": "v0.7.0", "common": COMMON, "own": OWN, "files": self.files, **over}
        with self.assertRaisesRegex(ValueError, what):
            notes.build(**args)

    def test_the_links_lead_to_the_attached_files(self):
        text = notes.build("v0.7.0", COMMON, OWN, self.files)
        self.assertIn("[a](https://github.com/DT5GEN/LARadio/releases/download/v0.7.0/SantaMonicaRadio-0.7.0-829.apk) 2 ", text)
        self.assertIn("/v0.7.0/SantaMonicaRadio-0.7.0-829-old-phones.apk)", text)
        self.assertNotIn("{{", text)
        self.assertNotIn("for us", text)

    def test_what_stops_a_release(self):
        self.fails("old-phones", files=self.files[:1])
        self.fails("0.7.1", tag="v0.7.1")
        self.fails("OTHER", common=COMMON + "{{OTHER}}")
        self.fails("NEWS_EN", own=OWN.replace("NEWS_EN", "X"))
        self.fails("not attached", common=COMMON + "[c](https://github.com/DT5GEN/LARadio/releases/download/v0.6.0/a.apk)")
        self.fails("longer", common=COMMON.replace("- x\n", "- x\n" * 13))

    def test_the_real_texts(self):
        folder = HERE.parents[1] / "docs" / "releases"
        # the versions before the common text have the whole description in their own file
        ours = [f for f in folder.glob("v*.md") if "<!-- NEWS -->" in f.read_text("utf-8")]
        self.assertTrue(ours)
        for f in ours:
            files = [self.file(f"SantaMonicaRadio-{f.stem[1:]}-9{s}.apk") for s in ("", "-old-phones")]
            text = notes.build(f.stem, (folder / "common.md").read_text("utf-8"), f.read_text("utf-8"), files)
            order = [text.index(s) for s in ("СКАЧАТЬ ДЛЯ ANDROID", "## Что умеет", "## Что нового", "## Как поставить", "## Что ещё не проверено", "## In English")]
            self.assertEqual(order, sorted(order), f.name)


if __name__ == "__main__":
    unittest.main()
