// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class RayStore {
    private static final String ALIAS = "javan.xray.v1";
    private final AtomicFile file;

    RayStore(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "ray.bin"));
    }

    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return gen.generateKey();
    }

    JSONObject read() throws Exception {
        if (!file.getBaseFile().exists()) return new JSONObject();
        byte[] data = file.readFully();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, data, 0, 12));
        return new JSONObject(new String(c.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8));
    }

    void save(JSONObject groups) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = c.doFinal(groups.toString().getBytes(StandardCharsets.UTF_8));
        if (encrypted.length > 12 * 1024 * 1024) throw new IOException();
        FileOutputStream out = file.startWrite();
        try {
            out.write(c.getIV());
            out.write(encrypted);
            file.finishWrite(out);
        } catch (Exception e) {
            file.failWrite(out);
            throw e;
        }
    }

    static String download(String address) throws Exception {
        URL url = new URL(address);
        for (int i = 0; i < 5; i++) {
            RayInput.validate(url);
            HttpsURLConnection http = (HttpsURLConnection) url.openConnection();
            try {
                http.setConnectTimeout(10000);
                http.setReadTimeout(15000);
                http.setUseCaches(false);
                http.setInstanceFollowRedirects(false);
                http.setRequestProperty("User-Agent", "v2rayNG/JavanVPN");
                int code = http.getResponseCode();
                if (code >= 300 && code < 400) {
                    url = new URL(url, http.getHeaderField("Location"));
                    continue;
                }
                if (code != 200) throw new IOException();
                try (InputStream in = http.getInputStream()) {
                    return RayInput.read(in);
                }
            } finally { http.disconnect(); }
        }
        throw new IOException();
    }

    static String label(JSONObject node, int index) {
        String tag = node.optString("tag").trim();
        return node.optString("protocol").toUpperCase(Locale.ROOT) + "  ·  "
                + (tag.isEmpty() ? "#" + (index + 1) : tag);
    }
}
