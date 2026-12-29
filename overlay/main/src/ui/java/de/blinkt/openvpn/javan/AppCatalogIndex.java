package de.blinkt.openvpn.javan;

import java.util.*;

/** Immutable metadata; never persist Drawable or credentials. */
final class AppCatalogIndex {
    // Increment whenever detector rules or persisted metadata change.
    static final int SCHEMA = 1;
    static final class Entry {
        final String pkg, name, lower, reason;
        final boolean launchable, bank, iranian;
        final long installedAt, updatedAt;
        Entry(String pkg, String name, boolean launchable, boolean iranian, boolean bank,
              String reason, long installedAt, long updatedAt) {
            this.pkg=pkg; this.name=name; this.lower=name.toLowerCase(Locale.ROOT);
            this.launchable=launchable; this.iranian=iranian; this.bank=bank; this.reason=reason;
            this.installedAt=installedAt; this.updatedAt=updatedAt;
        }
        boolean matches(long firstInstallTime, long lastUpdateTime) {
            return installedAt == firstInstallTime && updatedAt == lastUpdateTime;
        }
    }
    final String locale;
    final Map<String,Entry> byPackage;
    final Set<String> installed, detected;
    final List<Entry> entries;

    AppCatalogIndex(String locale, Collection<Entry> records) {
        this.locale=locale;
        Map<String,Entry> map=new HashMap<>();
        Set<String> iran=new HashSet<>();
        for(Entry e:records) {
            if(map.put(e.pkg,e)!=null) throw new IllegalArgumentException("Duplicate package");
            if(e.iranian) iran.add(e.pkg);
        }
        byPackage=Collections.unmodifiableMap(map);
        installed=Collections.unmodifiableSet(new HashSet<>(map.keySet()));
        detected=Collections.unmodifiableSet(iran);
        List<Entry> sorted=new ArrayList<>(map.values());
        sorted.sort(Comparator.comparing((Entry a)->!a.iranian).thenComparing(a->!a.bank)
                .thenComparing(a->a.name,String.CASE_INSENSITIVE_ORDER).thenComparing(a->a.pkg));
        entries=Collections.unmodifiableList(sorted);
    }
    Entry reusable(String currentLocale, String pkg, long installedAt, long updatedAt) {
        Entry e=byPackage.get(pkg);
        return locale.equals(currentLocale)&&e!=null&&e.matches(installedAt,updatedAt)?e:null;
    }
    boolean unchangedFrom(AppCatalogIndex previous) {
        if(previous==null||!locale.equals(previous.locale)||byPackage.size()!=previous.byPackage.size())return false;
        for(Entry e:entries)if(previous.byPackage.get(e.pkg)!=e)return false;
        return true;
    }
}

