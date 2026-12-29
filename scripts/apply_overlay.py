#!/usr/bin/env python3
"""Apply a small, auditable UI overlay to the pinned upstream source."""
import argparse
from pathlib import Path
import shutil
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
PACKAGE_ID = "ir.javan.vpn"
def exactly(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected exactly one occurrence of {old!r}")
    return text.replace(old, new)

def apply(upstream):
    upstream = Path(upstream)
    gradle = upstream / "main/build.gradle.kts"
    manifest = upstream / "main/src/main/AndroidManifest.xml"
    ui = upstream / "main/src/ui/AndroidManifest.xml"
    service = upstream / "main/src/main/java/de/blinkt/openvpn/core/OpenVPNService.java"
    profile = upstream / "main/src/main/java/de/blinkt/openvpn/VpnProfile.java"
    for p in (gradle, manifest, ui, service, profile):
        if not p.is_file(): raise FileNotFoundError(p)
    if "builder.addDisallowedApplication(pkg)" not in service.read_text() or "mAllowedAppsVpnAreDisallowed = true" not in profile.read_text():
        raise ValueError("Upstream VPN exclusion integration changed; inspect it first")
    g = gradle.read_text()
    m = manifest.read_text()
    u = ui.read_text()
    g = exactly(g, "    defaultConfig {", '    defaultConfig {\n        applicationId = "'+PACKAGE_ID+'"')
    g = exactly(g, '        applicationId = "ir.javan.vpn"', """        applicationId = "ir.javan.vpn"
        if (project.hasProperty("javanPreview")) {
            applicationId = "ir.javan.vpn.preview"
        }
        manifestPlaceholders["javanAppName"] = if (project.hasProperty("javanPreview")) "Javan VPN Preview" else "Javan VPN"
""")
    # Keep production keys off the build runner. Leave the APK unsigned if no local store was supplied.
    g = exactly(g, '                productFlavors["ovpn23"].signingConfig = signingConfigs.getByName("release")',
                '                if (project.hasProperty("keystoreFile")) productFlavors["ovpn23"].signingConfig = signingConfigs.getByName("release")')
    g = exactly(g, "minSdk = 23", "minSdk = 26")
    g = exactly(g, "versionCode = 225", "versionCode = 239")
    g = exactly(g, 'versionName = "0.7.69"', 'versionName = "2.3.0"')
    g = exactly(g, "    compileOptions {", "    compileOptions {\n        isCoreLibraryDesugaringEnabled = true")
    g = exactly(g, "dependencies {", """dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    uiImplementation(files("libs/libXray.aar"))
    uiImplementation("com.wireguard.android:tunnel:1.0.20260102")""")
    m = exactly(m, 'android:allowBackup="true"', 'android:allowBackup="false"')
    m = exactly(m, 'android:icon="@mipmap/ic_launcher"', 'android:icon="@drawable/javan_vpn_icon"')
    m = exactly(m, 'android:roundIcon="@mipmap/ic_launcher_round"', 'android:roundIcon="@drawable/javan_vpn_icon"')
    m = exactly(m, 'android:label="@string/app"', 'android:label="${javanAppName}"')
    for category in ("android.intent.category.LAUNCHER", "android.intent.category.LEANBACK_LAUNCHER"):
        u = exactly(u, f'<category android:name="{category}" />', "")
    u = exactly(u, '<application android:banner="@mipmap/banner_tv">', '''<queries><package android:name="com.cloudflare.cloudflareoneagent" /></queries>
    <application android:banner="@mipmap/banner_tv">
        <provider android:name=".javan.RayProvider" android:process=":xray"
            android:authorities="${applicationId}.xray" android:exported="false" />
        <service android:name=".javan.RayService" android:process=":xray" android:exported="false"
            android:permission="android.permission.BIND_VPN_SERVICE"
            android:foregroundServiceType="specialUse">
            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="vpn" />
            <intent-filter><action android:name="android.net.VpnService" /></intent-filter>
            <meta-data android:name="android.net.VpnService.SUPPORTS_ALWAYS_ON" android:value="false" />
        </service>
        <service android:name=".javan.RayRefreshJob" android:exported="true"
            android:permission="android.permission.BIND_JOB_SERVICE" />
        <service android:name=".javan.WireService" android:exported="false"
            android:foregroundServiceType="specialUse">
            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="User initiated WireGuard or WARP VPN session" />
        </service>
        <activity android:name=".javan.JavanHomeActivity"
            android:label="${javanAppName}"
            android:exported="true"
            android:theme="@android:style/Theme.Material.Light.NoActionBar">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>''')
    # Detect explicit external/manual OpenVPN stop or reconnect so smart mode never undoes it.
    disconnect = upstream/"main/src/main/java/de/blinkt/openvpn/activities/DisconnectVPN.java"
    disc = disconnect.read_text()
    marker = 'getSharedPreferences("javan_smart_control", MODE_PRIVATE).edit().putLong("manual_stop", android.os.SystemClock.elapsedRealtime()).apply();'
    for anchor in ('if (prefs.getBoolean("disableconfirmation", false)) {',
                   'if (which == DialogInterface.BUTTON_POSITIVE) {',
                   '} else if (which == DialogInterface.BUTTON_NEUTRAL) {'):
        disc = exactly(disc,anchor,anchor+"\n            "+marker)
    disconnect.write_text(disc)
    ET.fromstring(m); ET.fromstring(u)
    gradle.write_text(g); manifest.write_text(m); ui.write_text(u)
    # Keep upstream attribution and source/license files; only replace public-facing app label.
    for path in (upstream/"main/src/main/res").glob("values*/strings.xml"):
        s=path.read_text()
        s=re.sub(r'(<string name="app"[^>]*>).*?(</string>)',r'\g<1>Javan VPN\2',s, count=1)
        path.write_text(s)
    shutil.copytree(ROOT/"overlay",upstream,dirs_exist_ok=True)
    print("Applied Javan VPN overlay to",upstream)

if __name__ == "__main__":
    p=argparse.ArgumentParser();p.add_argument("upstream",type=Path);args=p.parse_args();apply(args.upstream)

