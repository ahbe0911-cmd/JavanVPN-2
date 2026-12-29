package de.blinkt.openvpn.javan;

import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=27, manifest=Config.NONE, application=android.app.Application.class)
public class RaySubscriptionTest {
    private static final long NOW = 1700000000000L;
    private static JSONArray nodes(String tag) throws Exception {
        return new JSONArray().put(new JSONObject().put("tag",tag).put("protocol","vless"));
    }
    private static JSONObject group(String url, long updated) throws Exception {
        return new JSONObject().put("url",url).put("updatedAt",updated).put("nodes",nodes("old"));
    }

    @Test public void intervalAndOpenCooldown() throws Exception {
        JSONObject g = group("https://example.invalid/sub", NOW - RaySubscription.HOUR);
        assertFalse(RaySubscription.due(g,NOW,0,true));
        assertFalse(RaySubscription.due(g,NOW,6,false));
        assertTrue(RaySubscription.due(g,NOW,1,false));
        assertTrue(RaySubscription.due(g,NOW,6,true));
        assertFalse(RaySubscription.due(g.put("attemptedAt",NOW-1000),NOW,6,true));
        assertFalse(RaySubscription.due(group("",0),NOW,6,true));
        assertFalse(RaySubscription.validHours(2));
    }

    @Test public void failedRefreshKeepsNodesAndSuccessTimestamp() throws Exception {
        JSONObject groups = new JSONObject().put("sub",group("https://example.invalid/sub",0))
                .put("direct",group("",0));
        assertTrue(RaySubscription.refresh(groups,NOW,6,true,url -> {throw new java.io.IOException();}));
        assertEquals("old",groups.getJSONObject("sub").getJSONArray("nodes").getJSONObject(0).getString("tag"));
        assertEquals(0,groups.getJSONObject("sub").getLong("updatedAt"));
        assertEquals(NOW,groups.getJSONObject("sub").getLong("attemptedAt"));
        assertFalse(groups.getJSONObject("direct").has("attemptedAt"));
        assertFalse(RaySubscription.refresh(groups,NOW+1000,6,true,url -> nodes("unexpected")));
    }

    @Test public void successKeepsIdentityIfUnchangedAndRotatesIfChanged() throws Exception {
        JSONObject groups = new JSONObject().put("sub",group("https://example.invalid/sub",0));
        assertTrue(RaySubscription.refresh(groups,NOW,6,false,url -> nodes("old")));
        assertTrue(groups.has("sub"));
        assertEquals(NOW,groups.getJSONObject("sub").getLong("updatedAt"));
        assertTrue(RaySubscription.refresh(groups,NOW+RaySubscription.HOUR,1,false,url -> nodes("new")));
        assertFalse(groups.has("sub"));
        assertEquals(1,groups.length());
        JSONObject fresh = groups.getJSONObject(groups.keys().next());
        assertEquals("new",fresh.getJSONArray("nodes").getJSONObject(0).getString("tag"));
        assertEquals(NOW+RaySubscription.HOUR,fresh.getLong("updatedAt"));
    }

    @Test public void emptyResponseKeepsOldServers() throws Exception {
        JSONObject groups = new JSONObject().put("sub",group("https://example.invalid/sub",0));
        assertTrue(RaySubscription.refresh(groups,NOW,1,false,url -> new JSONArray()));
        assertEquals("old",groups.getJSONObject("sub").getJSONArray("nodes").getJSONObject(0).getString("tag"));
        assertEquals(0,groups.getJSONObject("sub").getLong("updatedAt"));
    }
}
