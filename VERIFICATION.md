# Verification — v2.0.0
- 12 local tests passed; the integration test requiring the Android upstream checkout was skipped.
- The public build repository was prepared from a clean source snapshot. No personal VPN profiles, signing stores or actual private keys are included.
- The workflow builds a production unsigned APK, verifies its native libraries, and also builds an independently installable preview with a temporary test signature. A production upgrade still requires the user's original signing key.
- Android CI and physical-phone validation are separate from the local source tests; check the current workflow result and test actual connectivity before use.

---

# Verification — v0.1.0
- GitHub connector inspected upstream v0.7.69 and confirmed pinned commit, Gradle variants, service exclusion API, profile save, profile importer, connection launch and status listener signatures.
- The overlay was applied successfully to exact tagged upstream files retrieved through the connector (partial fixture, not complete upstream checkout).
- 3 static integration checks passed against the fixture: strict replacement, dashboard wiring and real-source exclusion integration.
- Both modified manifests parsed as XML. Bootstrap shell syntax passed. CI workflow parsed as YAML.
- Complete upstream clone failed in this environment due to certificate verification, and Android SDK/JDK compiler were unavailable. No Java compilation, native build, Android runtime or actual VPN connection has been verified.
- No APK is included. The CI workflow is provided but has not been run.

