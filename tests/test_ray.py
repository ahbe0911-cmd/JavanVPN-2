import pathlib
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / "overlay/main/src/ui/java/de/blinkt/openvpn/javan"


class RayTests(unittest.TestCase):
    @unittest.skipUnless(shutil.which("java"), "requires Java")
    def test_subscription_input(self):
        with tempfile.TemporaryDirectory() as out:
            if not shutil.which("javac"):
                import re
                parts=[(ROOT/"tests/RayInputTest.java").read_text(),(SRC/"RayInput.java").read_text()]
                imports=list(dict.fromkeys(i for part in parts for i in re.findall(r"^import .*?;",part,re.M)))
                bodies=[re.sub(r"^(?:package|import) .*?;\s*","",part,flags=re.M) for part in parts]
                combined=pathlib.Path(out)/"RayInputTest.java"
                combined.write_text("\n".join(imports)+"\n"+"\n".join(bodies))
                subprocess.run(["java",str(combined)],check=True)
                return
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", out, str(SRC / "RayInput.java"),
                            str(ROOT / "tests/RayInputTest.java")], check=True)
            subprocess.run(["java", "-cp", out, "de.blinkt.openvpn.javan.RayInputTest"], check=True)

    def test_services(self):
        main = ROOT / "upstream/main"
        if not main.exists():
            self.skipTest("requires bootstrap")
        android = "{http://schemas.android.com/apk/res/android}"
        for flavor, name in (("main", ".core.OpenVPNService"), ("ui", ".javan.RayService")):
            xml = ET.parse(main / "src" / flavor / "AndroidManifest.xml")
            services = [s for s in xml.findall("application/service") if s.get(android+"name") == name]
            self.assertEqual(len(services), 1)
            self.assertEqual(services[0].get(android+"permission"), "android.permission.BIND_VPN_SERVICE")
        self.assertIn('uiImplementation(files("libs/libXray.aar"))', (main / "build.gradle.kts").read_text())

    def test_four_tabs_and_process_boundary(self):
        home = (SRC / "JavanHomeActivity.java").read_text()
        self.assertIn("ovpnTab,rayTab,wireTab,warpTab", home)
        self.assertIn("ray.ping(id)", home)
        self.assertIn('put("name", "tun0")', (SRC / "RayCore.java").read_text())
        self.assertNotIn("RayCore.", (SRC / "RayUi.java").read_text())
        script = (ROOT / "scripts/apply_overlay.py").read_text()
        self.assertEqual(script.count('android:process=":xray"'), 2)
