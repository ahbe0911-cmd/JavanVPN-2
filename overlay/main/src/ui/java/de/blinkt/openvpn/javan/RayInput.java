// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import java.net.URL;
import java.io.*;
import java.util.Base64;
import java.nio.charset.StandardCharsets;

final class RayInput {
    static String normalize(String text) throws IOException {
        text = text.replace("\uFEFF", "").trim();
        if (text.isEmpty() || text.length() > 4194304) throw new IOException();
        if (!text.contains("://") && !text.startsWith("{")) {
            String compact = text.replaceAll("\\s+", "").replace('-', '+').replace('_', '/');
            try {
                text = new String(Base64.getDecoder().decode(compact), StandardCharsets.UTF_8).trim();
            } catch (IllegalArgumentException ex) { throw new IOException(); }
        }
        return text;
    }

    static void validate(URL url) throws IOException {
        if (!"https".equals(url.getProtocol()) || url.getHost().isEmpty()
                || url.getUserInfo() != null) throw new IOException();
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) != -1;) {
            if (data.size() + n > 4194304) throw new IOException();
            data.write(buf, 0, n);
        }
        return data.toString("UTF-8");
    }
}
