// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.JSONObject;

/** Bridge the common v2rayN Base64 JSON VMess format to libXray's URI format. */
final class RayLinks {
    static String compatible(String text) {
        if (text.startsWith("{")) return text;
        StringBuilder result = new StringBuilder();
        for (String line : text.split("\\r?\\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("vmess://") && !trimmed.contains("@")) {
                try { line = vmess(trimmed.substring(8)); }
                catch (Exception ignored) { /* Native parser will reject malformed/unsupported entries. */ }
            }
            result.append(line).append('\n');
        }
        return result.toString();
    }

    private static String vmess(String encoded) throws Exception {
        String base64 = encoded.replace('-', '+').replace('_', '/');
        JSONObject json = new JSONObject(new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8));
        String id = java.util.UUID.fromString(json.getString("id")).toString();
        int port = json.getInt("port");
        if (port < 1 || port > 65535 || json.optInt("aid", 0) != 0) throw new IllegalArgumentException();
        String address = json.getString("add");
        URI endpoint = new URI("vmess", id, address, port, null, null, null);
        if (endpoint.getHost() == null) throw new IllegalArgumentException();
        String net = json.optString("net", "tcp");
        if (!java.util.Arrays.asList("tcp","raw","ws","grpc","kcp","httpupgrade","xhttp","splithttp").contains(net))
            throw new IllegalArgumentException();
        String tls = json.optString("tls");
        if (!tls.isEmpty() && !"none".equals(tls) && !"tls".equals(tls)) throw new IllegalArgumentException();
        StringBuilder query = new StringBuilder();
        add(query, "encryption", json.optString("scy", "auto"));
        add(query, "type", net);
        add(query, "security", "tls".equals(tls) ? "tls" : "none");
        add(query, "headerType", json.optString("type"));
        add(query, "host", json.optString("host"));
        add(query, "path", json.optString("path"));
        if ("grpc".equals(net)) add(query, "serviceName", json.optString("path"));
        if ("kcp".equals(net)) add(query, "seed", json.optString("path"));
        for (String key : new String[]{"sni","alpn","fp"}) add(query,key,json.optString(key));
        return endpoint.toASCIIString() + "?" + query + "#" + escape(json.optString("ps"));
    }

    private static void add(StringBuilder query, String key, String value) {
        if (value.isEmpty()) return;
        if (query.length() != 0) query.append('&');
        query.append(key).append('=').append(escape(value));
    }

    private static String escape(String text) {
        return android.net.Uri.encode(text);
    }
}
