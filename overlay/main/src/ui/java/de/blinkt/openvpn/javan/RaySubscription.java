// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Refresh only HTTPS groups. A failed fetch never replaces a previously usable group. */
final class RaySubscription {
    static final long HOUR = 3600000L;
    static final long OPEN_COOLDOWN = 5 * 60000L;
    static boolean validHours(int hours) {
        return hours == 0 || hours == 1 || hours == 6 || hours == 12 || hours == 24;
    }

    interface Fetcher { JSONArray fetch(String url) throws Exception; }

    static boolean due(JSONObject group, long now, int hours, boolean opening) {
        if (!validHours(hours) || hours == 0 || group.optString("url").isEmpty()) return false;
        long last = group.optLong("updatedAt", 0);
        long attempt = group.optLong("attemptedAt", 0);
        return (attempt == 0 || now < attempt || now - attempt >= OPEN_COOLDOWN)
                && (last == 0 || now < last || now - last >= (opening ? OPEN_COOLDOWN : hours * HOUR));
    }

    /** Mutates only the supplied in-memory snapshot; provider persists atomically afterwards. */
    static boolean refresh(JSONObject groups, long now, int hours, boolean opening, Fetcher fetcher) throws Exception {
        ArrayList<String> ids = new ArrayList<>();
        for (Iterator<String> it = groups.keys(); it.hasNext();) ids.add(it.next());
        boolean dirty = false;
        for (String id : ids) {
            JSONObject group = groups.getJSONObject(id);
            if (!due(group, now, hours, opening)) continue;
            group.put("attemptedAt", now);
            dirty = true;
            JSONArray next;
            try {
                next = fetcher.fetch(group.getString("url"));
                if (next == null || next.length() == 0 || next.length() > 2000) throw new IllegalArgumentException();
            } catch (Exception | LinkageError ignored) {
                continue;
            }
            JSONArray previous = group.getJSONArray("nodes");
            group.put("updatedAt", now);
            if (!previous.toString().equals(next.toString())) {
                // Invalidate stale index-based selections when a subscription changes or reorders.
                groups.remove(id);
                groups.put(UUID.randomUUID().toString(), group.put("nodes", next));
            }
        }
        return dirty;
    }
}
