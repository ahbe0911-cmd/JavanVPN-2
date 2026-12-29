package de.blinkt.openvpn.javan;

import java.time.Instant;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=27, manifest=Config.NONE, application=android.app.Application.class)
public class TehranClockTest {
    @Test public void persianNewYearAtTehranMidnight(){
        TehranClock clock=new TehranClock();
        long now=Instant.parse("2025-03-20T20:30:00Z").toEpochMilli();
        assertEquals("۲۳:۵۹",clock.time(now-1000));
        assertTrue(clock.date(now-1000).contains("۳۰ اسفند ۱۴۰۳"));
        assertEquals("۰۰:۰۰",clock.time(now));
        assertTrue(clock.date(now).contains("۱ فروردین ۱۴۰۴"));
    }
}

