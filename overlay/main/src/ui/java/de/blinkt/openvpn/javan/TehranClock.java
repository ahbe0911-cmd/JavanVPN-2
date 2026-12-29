package de.blinkt.openvpn.javan;

import android.icu.text.SimpleDateFormat;
import android.icu.util.TimeZone;
import android.icu.util.ULocale;
import java.util.Date;

/** Activity-owned. The formatter is only used on the UI thread. */
final class TehranClock {
    private static final ULocale FA = new ULocale("fa_IR@calendar=persian;numbers=arabext");
    private final SimpleDateFormat date = format("EEEE d MMMM yyyy");
    private final SimpleDateFormat time = format("HH:mm");

    private static SimpleDateFormat format(String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, FA);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Tehran"));
        return f;
    }
    String date(long now) { return date.format(new Date(now)); }
    String time(long now) { return time.format(new Date(now)); }
}

