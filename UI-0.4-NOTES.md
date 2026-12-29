# Javan VPN 0.4 (UI-only)

- Four cached native Android views, one persistent navigation bar. No profile refresh, package scan or page creation in showTab.
- Background installed-app metadata catalog, recyclable ListView rows, search state retained. UI display snapshot does not replace effective() used by connect().
- Dark original Material 3-inspired palette, packaged Vazirmatn Regular/Bold (SIL OFL; license included), two existing traffic-value tiles, animated custom Canvas ring, RTL.
- Original OpenVPN integration and 18 protected methods verified byte-for-byte via regression tests against 0.3.0. Existing policy and selection storage keys unchanged.
- 130ms tab fade, 140ms icon animation. Actual frame rate and layout across devices need real-device instrumentation. No claim of measured 60fps.
- Traffic tiles show existing cumulative MB, not new speed calculations. Profile refresh still runs through the original lifecycle/selection path; the connection path still uses original effective().

