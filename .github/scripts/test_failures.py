"""python -m unittest discover -s .github/scripts"""
import importlib.util
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("failures", HERE / "failures.py")
failures = importlib.util.module_from_spec(spec)
spec.loader.exec_module(failures)

LOG = """> Task :app:compileDebugKotlin
e: file:///home/runner/work/LARadio/LARadio/android/app/src/main/java/A.kt:12:5 Unresolved reference: x
TopLineTest > the line stands level FAILED
    java.lang.AssertionError at TopLineTest.kt:115
* What went wrong:
Execution failed for task ':app:testDebugUnitTest'.
"""
XML = """<testsuite name="app.smradio.ui.TopLineTest" tests="2" failures="1">
<testcase name="the line stands level" classname="app.smradio.ui.TopLineTest"><failure message="java.lang.AssertionError: time 25..54, the line is 25..56" type="x">java.lang.AssertionError: time 25..54
 at app.smradio.ui.TopLineTest.level(TopLineTest.kt:115)</failure></testcase>
<testcase name="another" classname="app.smradio.ui.TopLineTest"/>
</testsuite>"""


class Failures(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.root = Path(self.dir.name)
        results = self.root / "app/build/test-results/testDebugUnitTest"
        results.mkdir(parents=True)
        (results / "TEST-a.xml").write_text(XML, "utf-8")
        (results / "TEST-cut.xml").write_text("<testsuite", "utf-8")

    def test_a_failed_test_is_named_with_what_it_said(self):
        self.assertEqual([("app.smradio.ui.TopLineTest", "the line stands level", "java.lang.AssertionError: time 25..54, the line is 25..56")], failures.tests(self.root))

    def test_annotations_lead_to_the_line_and_hold_one_line_each(self):
        notes = failures.annotations(LOG, failures.tests(self.root))
        self.assertEqual("::error file=android/app/src/main/java/A.kt,line=12,col=5::Unresolved reference: x", notes[0])
        self.assertEqual("::error title=TopLineTest::the line stands level%0Ajava.lang.AssertionError: time 25..54, the line is 25..56", notes[1])

    def test_a_failure_of_neither_kind_says_what_went_wrong(self):
        log = "* What went wrong:\nExecution failed for task ':app:minifyReleaseWithR8'.\n> Missing class a.B\n\n* Try:\n"
        self.assertEqual(["::error title=Build::Execution failed for task ':app:minifyReleaseWithR8'.%0A> Missing class a.B"], failures.annotations(log, []))
        self.assertIn("minifyReleaseWithR8", failures.summary(log, []))

    def test_the_page_has_the_names_of_the_tests(self):
        page = failures.summary(LOG, failures.tests(self.root))
        self.assertIn("the line stands level", page)
        self.assertIn("time 25..54", page)


if __name__ == "__main__":
    unittest.main()
