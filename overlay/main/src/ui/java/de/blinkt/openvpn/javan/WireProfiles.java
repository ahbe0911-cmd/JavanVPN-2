package de.blinkt.openvpn.javan;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.security.keystore.*;
import android.util.Base64;
import com.wireguard.config.Config;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class WireProfiles {
    private static final String ALIAS = "javan.wire.v1";
    private final Context context;
    private final SharedPreferences prefs;

    WireProfiles(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences(ALIAS, Context.MODE_PRIVATE);
    }

    Map<String,String> names() {
        Map<String,String> names = new TreeMap<>();
        for (String key : prefs.getAll().keySet())
            if (Protocol.of(key).encrypted()) names.put(key, prefs.getString(key, ""));
        return names;
    }

    void remove(String id) {
        prefs.edit().remove(id).remove("data."+id).apply();
    }

    private static synchronized SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (key != null || !create) return key;
        KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    String add(Uri uri, Protocol protocol) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String name = protocol.label;
        try (Cursor c = resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
        }
        try (InputStream in = resolver.openInputStream(uri)) {
            return add(name,in,protocol);
        }
    }

    synchronized String add(String name, InputStream in, Protocol protocol) throws Exception {
        if (!protocol.encrypted()) throw new IllegalArgumentException();
        name = name.replaceFirst("(?i)\\.conf$","").replaceAll("[\\p{Cntrl}\\p{Cf}]","").trim();
        if (name.isEmpty()) name = protocol.label;
        name = name.substring(0,Math.min(80,name.length()));
        Config config = WireConfig.parse(in);
        String id = protocol.prefix+UUID.randomUUID();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] data = cipher.doFinal(config.toWgQuickString().getBytes(StandardCharsets.UTF_8));
        String value = Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+"."+
                Base64.encodeToString(data,Base64.NO_WRAP);
        Collection<String> used = names().values();
        String unique = name;
        for (int i=2; used.contains(unique); i++) unique = name+" ("+i+")";
        if (!prefs.edit().putString(id,unique).putString("data."+id,value).commit()) throw new IOException();
        return id;
    }

    Config read(String id, Set<String> direct) throws Exception {
        String value = prefs.getString("data."+id,"");
        int sep = value.indexOf('.');
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),
                new GCMParameterSpec(128,Base64.decode(value.substring(0,sep),Base64.NO_WRAP)));
        cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        Config config = Config.parse(new ByteArrayInputStream(cipher.doFinal(
                Base64.decode(value.substring(sep+1),Base64.NO_WRAP))));
        return WireConfig.withPolicy(config,direct);
    }

}

