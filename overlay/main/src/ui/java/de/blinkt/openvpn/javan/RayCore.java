// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import libXray.LibXray;
import org.json.*;
import java.io.IOException;

final class RayCore {
    private static JSONObject call(String method, JSONObject payload) throws Exception {
        JSONObject request = new JSONObject().put("apiVersion", 3)
                .put("method", method).put("payload", payload);
        JSONObject result = new JSONObject(LibXray.invoke(request.toString()));
        if (!result.getBoolean("success")) {
            String err = result.optString("error").toLowerCase(java.util.Locale.ROOT);
            if ("runXray".equals(method)) {
                if (err.contains("tun") || err.contains("file descriptor")) stage = "اتصال موتور به تونل اندروید";
                else if (err.contains("outbound") || err.contains("config")) stage = "اعتبارسنجی پیکربندی سرور";
                else if (err.contains("already running")) stage = "توقف اتصال قبلی";
            }
            throw new IOException("Xray request failed");
        }
        return result.optJSONObject("data");
    }

    static JSONArray parse(String text) throws Exception {
        JSONArray nodes = call("convertShareLinksToXrayJson",
                new JSONObject().put("text", RayLinks.compatible(RayInput.normalize(text)))).getJSONArray("outbounds");
        if (nodes.length() == 0 || nodes.length() > 2000) throw new IOException();
        return nodes;
    }

    // The library tests the configured outbound with its own temporary core, before opening the TUN.
    static boolean smartProbe(JSONObject node) throws Exception {
        JSONObject config=new JSONObject().put("outbounds",new JSONArray().put(node));
        JSONObject item=new JSONObject().put("xrayJson",config.toString());
        JSONObject payload=new JSONObject().put("configs",new JSONArray().put(item))
                .put("timeout",4).put("url",SmartHealth.URL_204);
        JSONArray results=call("pingBatch",payload).getJSONArray("results");
        return results.length()==1&&results.getJSONObject(0).optBoolean("success");
    }
    static String stage;

    static void start(int fd, JSONObject node, android.net.VpnService service) throws Exception {
        JSONObject tun = new JSONObject().put("protocol", "tun")
                .put("settings", new JSONObject().put("name", "tun0").put("mtu", 1500));
        JSONObject config = new JSONObject()
                .put("env", new JSONObject().put("xray.tun.fd", Integer.toString(fd)))
                .put("log", new JSONObject().put("loglevel", "none"))
                .put("inbounds", new JSONArray().put(tun))
                .put("outbounds", new JSONArray().put(node));
        stage = "تنظیم DNS";
        LibXray.setDNS(socket -> service.protect((int) socket), "1.1.1.1:53");
        stage = "شروع موتور Xray";
        call("runXray", new JSONObject().put("xrayJson", config.toString()));
    }

    static void stop() throws Exception {
        try { call("stopXray", new JSONObject()); }
        finally { LibXray.resetDNS(); }
    }
}
