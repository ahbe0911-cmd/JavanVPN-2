import unittest, tempfile, pathlib, sys, re, hashlib, subprocess, shutil
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"scripts"))
from apply_overlay import apply, exactly
ROOT=pathlib.Path(__file__).resolve().parents[1]
class OverlayTests(unittest.TestCase):
    def test_exact_replacement(self):
        self.assertEqual(exactly("a b","a","c"),"c b")
        with self.assertRaises(ValueError): exactly("a a","a","b")
    def test_dashboard_exclude_wiring(self):
        s=(ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan/JavanHomeActivity.java").read_text()
        for required in ("p.mAllowedAppsVpn=new HashSet<>(draft)", "p.mAllowedAppsVpnAreDisallowed=true", "p.mAllowAppVpnBypass=false", "ProfileManager.saveProfile(this,p)", "LaunchVPN.EXTRA_KEY", "VpnStatus.addStateListener", "ACTION_OPEN_DOCUMENT"):
            self.assertIn(required,s)
    def test_launch_intent_contract(self):
        s=(ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan/JavanHomeActivity.java").read_text()
        self.assertIn("new Intent(this,LaunchVPN.class).setAction(Intent.ACTION_MAIN)",s)
        self.assertIn("class PowerView",s)
        self.assertIn("LaunchVPN.EXTRA_KEY",s)
    def test_policy_and_navigation(self):
        s=(ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan/JavanHomeActivity.java").read_text()
        for item in ("IranianAppDetector.effective(direct,detectedUi,forceVpn", "policy_migrated", "final Set<String> draft=effective()", 'prefs.getBoolean("iran_auto",true)', "catalogWorker.submit", "requestConnection()"):
            self.assertIn(item,s)
        home=s.split("private void home(){",1)[1].split("private LinearLayout scrollBody",1)[0]
        self.assertIn("scrollBody()",home)
        self.assertNotIn("heroStage",home)
        self.assertIn("engineButtons",home)
    def test_ui_navigation_does_not_rebuild_or_scan(self):
        s=(ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan/JavanHomeActivity.java").read_text()
        nav=s.split("private void showTab(int target){",1)[1].split("private void home(){",1)[0]
        for forbidden in ("removeAllViews", "profileList(", "effective(", "getInstalledApplications", "split()", "locations()", "refresh()"):
            self.assertNotIn(forbidden,nav)
        for required in ("pages[i].setVisibility", "setDuration(130)", "catalogWorker.submit", "extends BaseAdapter", "convert.getTag()"):
            self.assertIn(required,s)
    def test_original_connection_and_policy_methods_byte_identical(self):
        s=(ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan/JavanHomeActivity.java").read_text()
        expected={"isRunning":"e9002d1f8c9115a5b7b3dd0dfa573fa939e4e4bed545005f806b454f0b92ffad","loadPolicy":"fad7b4e29ca7e39e43b24eced685677b583c93f11507fdb046a49da84b4fbd71","savePolicy":"ed8376409878594b744490bff5ae6fd993f75d2cfb1e0eed5f8e1af15542d833","possibleBank":"baaecf74bda4533f94449de3f48296885e859f9934c6bf3137bef690031b49d3","isBusy":"584963cb3a87f8463b9be16eba0a4b95ecb22e1802b5217468f5bb4f1a654add","toggle":"ac909c32ec19a445c2d11fd17ea8922736fc06744ee6d9a9afd904784b13aff2","openLogs":"15c085e1e9ce7eee40d61278930263ac24e829bdb2d945031cf5eb842e429d72","profileList":"c8f878c8312e4b08268dd4d328beaf6ad770dfd899f3e9769ad33528d8d9aaf1","showProfiles":"f2e5d5afb258fc4b10904becbe977f8a680758b45af7ed8482672d292f94975c","onStart":"81d4eebe179d8754aa396e16a816d633fb203b4343965ba50081e7ec1c57f4c2","onStop":"91cbee0d396bdd3bd666c08d6e1318f9c7b71537c16c3ccc606e683ac2f2d505","pickProfile":"519722f956af41b4f678ea707166f2893f06a5985696dc90114926f2af492f78","connect":"ccf650ba517344e59099697896f1781934467673a497cc3282c88973b5520b33","setConnectedVPN":"bbfe3ae97fe655ce997979a4dc5a7af9496dd235310cff44908622624174a4be"}
        for name,digest in expected.items():
            m=re.search(r"(?:private|public|protected) [\w<>]+ "+name+r"\([^)]*\)\s*\{",s)
            self.assertIsNotNone(m,name)
            j=m.end();depth=1
            while depth:
                if s[j]=="{":depth+=1
                elif s[j]=="}":depth-=1
                j+=1
            self.assertEqual(hashlib.sha256(s[m.start():j].encode()).hexdigest(),digest,name)
    def test_detector_country_and_manual_override(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        if shutil.which("javac"):
            with tempfile.TemporaryDirectory() as d:
                subprocess.run(["javac","-encoding","UTF-8","-d",d,str(src/"IranianAppDetector.java"),str(src/"CountryParser.java"),str(ROOT/"tests/SmartUiTest.java")],check=True)
                subprocess.run(["java","-cp",d,"SmartUiTest"],check=True)
        else:
            self.run_java_source("SmartUiTest",[src/"IranianAppDetector.java",src/"CountryParser.java",ROOT/"tests/SmartUiTest.java"])
    def test_cache_connection_and_refresh_contract(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        s=(src/"JavanHomeActivity.java").read_text()
        gate=s.split("private void requestConnection(){",1)[1].split("private void refreshTimer",1)[0]
        self.assertIn("autoIran&&!catalogReady",gate)
        self.assertNotIn("||catalogLoading",gate)
        self.assertIn("queuedConnectId=selectedId",gate)
        effective=s.split("private Set<String> effective(){",1)[1].split("private void loadPolicy",1)[0]
        self.assertIn("if(catalogReady)return displayPlan()",effective)
        self.assertNotIn("getInstalledApplications",effective)
        self.assertNotIn("getInstalledPackages",effective)
        resume=s.split("protected void onResume()",1)[1].split("protected void onStart()",1)[0]
        self.assertIn("if(!catalogChecked&&!catalogLoading)loadAppCatalog()",resume)
        worker=s.split("private void loadAppCatalog(boolean force)",1)[1].split("private void finishCatalog",1)[0]
        self.assertIn("previous.reusable(locale,pkg,info.firstInstallTime,info.lastUpdateTime)",worker)
        self.assertIn("next.unchangedFrom(previous)",worker)
        self.assertNotIn("getApplicationIcon",worker)
        self.assertIn("ACTION_PACKAGE_ADDED",s)
        self.assertIn("ACTION_PACKAGE_REMOVED",s)
        self.assertIn("ACTION_PACKAGE_REPLACED",s)
        self.assertIn("if(saved!=null){catalogPersisted=true;publishCatalog(saved);}",s)
        self.assertIn("catalogStore.write(next)",worker)
        self.assertIn('prefs.edit().putString("snapshot",raw).commit()', (src/"AppCatalogStore.java").read_text())
    def test_cache_metadata(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        if not shutil.which("java"): self.skipTest("Java unavailable")
        if shutil.which("javac"):
            with tempfile.TemporaryDirectory() as d:
                subprocess.run(["javac","-encoding","UTF-8","-d",d,str(src/"IranianAppDetector.java"),str(src/"AppCatalogIndex.java"),str(ROOT/"tests/AppCatalogIndexTest.java")],check=True)
                subprocess.run(["java","-cp",d,"de.blinkt.openvpn.javan.AppCatalogIndexTest"],check=True)
        else:
            # JDK 11+ source launcher can compile one combined source even if javac isn't installed.
            with tempfile.TemporaryDirectory() as d:
                combined=pathlib.Path(d)/"AppCatalogIndexTest.java"
                parts=[(ROOT/"tests/AppCatalogIndexTest.java").read_text(),(src/"IranianAppDetector.java").read_text(),(src/"AppCatalogIndex.java").read_text()]
                imports=[]; bodies=[]
                for part in parts:
                    imports.extend(re.findall(r"^import .*?;",part,re.M))
                    bodies.append(re.sub(r"^(?:package|import) .*?;\s*","",part,flags=re.M).replace("public final class IranianAppDetector","final class IranianAppDetector"))
                combined.write_text("\n".join(dict.fromkeys(imports))+"\n"+"\n".join(bodies))
                subprocess.run(["java",str(combined)],check=True)
    def test_four_protocol_callbacks(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        home=(src/"JavanHomeActivity.java").read_text()
        for item in ("request==PICK_PROFILE", "new Intent(this,ConfigConverter.class)",
                     "request==PICK_WIRE", "request==ALLOW_WIRE", "expected.equals(selectedId)",
                     "if(isRunning()||!wireSelected()){toggle();return;}",
                     "if(WireService.current!=null||showingWire||showingRay)return;",
                     "listening&&!showingRay&&WireService.current==null&&level==ConnectionStatus.LEVEL_CONNECTED",
                     "WireService.connect(this,selectedId,effective())","ray.connect()","RayService.class).setAction(\"connect\")"):
            self.assertIn(item,home)
        service=(src/"WireService.java").read_text()
        for item in ("State.UP,config","State.DOWN,null","latestHandshakeEpochMillis()","START_NOT_STICKY"):
            self.assertIn(item,service)
    def test_server_tabs_and_latency(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        s=(src/"JavanHomeActivity.java").read_text()
        locations=s.split("private void locations(){",1)[1].split("private TextView flagTile",1)[0]
        self.assertNotIn("scrollBody()",locations)
        for token in ("changeProtocol(Protocol.OPENVPN)", "changeProtocol(Protocol.V2RAY)", "changeProtocol(Protocol.WIREGUARD)", "changeProtocol(Protocol.WARP)", "rowsPerPage", "nextPage", "previousPage", "country.flag"):
            self.assertIn(token,locations)
        self.run_java_source("ServerLatencyTest",[src/"ServerLatency.java",ROOT/"tests/ServerLatencyTest.java"])
    def run_java_source(self, name, paths):
        if not shutil.which("java"): self.skipTest("Java unavailable")
        with tempfile.TemporaryDirectory() as d:
            combined=pathlib.Path(d)/(name+".java")
            parts=[p.read_text() for p in paths]
            imports=list(dict.fromkeys(i for part in parts for i in re.findall(r"^import .*?;",part,re.M) if not i.startswith("import de.blinkt.openvpn.javan.")))
            bodies=[re.sub(r"^(?:package|import) .*?;\s*","",part,flags=re.M).replace("public final class","final class") for part in parts]
            bodies.sort(key=lambda part: 0 if re.search(r"\bclass "+name+r"\b",part) else 1)
            combined.write_text("\n".join(imports)+"\n"+"\n".join(bodies))
            subprocess.run(["java",str(combined)],check=True)
    def test_manual_choice_and_warp_profiles(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        s=(src/"JavanHomeActivity.java").read_text()
        self.assertIn("Protocol.of(id)==browseProtocol",s)
        self.assertIn("importWire(data.getData(),importProtocol)",s)
        self.assertIn("wires.add(title,new java.io.ByteArrayInputStream(raw),type)",s)
        self.assertIn("wires.add(uri,type)",s)
        select=s.split("void selectProfile(String id)",1)[1].split("private void importWire",1)[0]
        self.assertNotIn("dispatchConnection()",select)
        self.assertNotIn("requestConnection()",select)
        refresh=s.split("private void refresh() {",1)[1].split("private void updateControls()",1)[0]
        self.assertNotIn("all.get(0)",refresh)
        self.assertNotIn("iterator().next()",refresh)
        self.run_java_source("ProtocolTest",[src/"Protocol.java",ROOT/"tests/ProtocolTest.java"])

    def test_smart_scan_ranking_and_integration(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        self.run_java_source("SmartSelectorTest",[src/"SmartSelector.java",src/"ServerLatency.java",src/"Protocol.java",ROOT/"tests/SmartSelectorTest.java"])
        home=(src/"JavanHomeActivity.java").read_text()
        for token in ("اتصال هوشمند","اتصال دستی","r.allIds.addAll(ray.names().keySet())","r.allIds.addAll(wireNames.keySet())",
                      "SmartSelector.scanFast(ids,preferred,smartWorkers","SmartSelector.next","SmartHealth.verify",
                      "SmartPhase.STOPPING","r.stopAck","r.wire.userStopped","restoreManualSelection()",
                      "if(smart!=r||r.phase!=SmartPhase.CONNECTING||destroyed)return;",
                      "if(now>=r.stopNotBefore&&!vpnActive()&&!SmartHealth.hasVisibleVpn(this)"):
            self.assertIn(token,home)
        health=(src/"SmartHealth.java").read_text()
        self.assertIn("network.openConnection",health)
        self.assertIn("TRANSPORT_VPN",health)
        self.assertIn("getResponseCode()==204",health)
        self.assertIn('call("pingBatch",payload)',(src/"RayCore.java").read_text())
        self.assertIn('manual_stop',(ROOT/"scripts/apply_overlay.py").read_text())
    def test_organization_warp_handoff_and_fast_windows(self):
        src=ROOT/"overlay/main/src/ui/java/de/blinkt/openvpn/javan"
        self.run_java_source("WarpOrganizationTest",[src/"WarpOrganization.java",ROOT/"tests/WarpOrganizationTest.java"])
        home=(src/"JavanHomeActivity.java").read_text()
        for token in ("WarpOrganization.enrollment(team)","setPackage(WarpOrganization.PACKAGE)",
                      "browseProtocol==Protocol.WARP?View.VISIBLE:View.GONE","warp_org_team",
                      "smartProbeCache","MAX_SCAN_ROUNDS","result.deferred","r.preflightPassed",
                      "smart_last_success","showWarpOrganization()"):
            self.assertIn(token,home)
        self.assertIn("com.cloudflare.cloudflareoneagent",(ROOT/"scripts/apply_overlay.py").read_text())

    def test_real_upstream_if_available(self):
        up=ROOT/"upstream"
        if not up.exists(): self.skipTest("Run scripts/bootstrap.sh first for real-source checks")
        self.assertIn('com.wireguard.android:tunnel:1.0.20260102',(up/"main/build.gradle.kts").read_text())
        self.assertIn('.javan.WireService',(up/"main/src/ui/AndroidManifest.xml").read_text())
        self.assertIn('applicationId = "ir.javan.vpn"',(up/"main/build.gradle.kts").read_text())
        self.assertIn("builder.addDisallowedApplication(pkg)",(up/"main/src/main/java/de/blinkt/openvpn/core/OpenVPNService.java").read_text())
        self.assertTrue((up/"main/src/ui/java/de/blinkt/openvpn/javan/JavanHomeActivity.java").is_file())
if __name__=="__main__": unittest.main()

