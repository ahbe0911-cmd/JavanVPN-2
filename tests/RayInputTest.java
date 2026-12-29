package de.blinkt.openvpn.javan;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class RayInputTest {
    interface Operation { void run() throws Exception; }
    static void reject(Operation op) throws Exception {
        try { op.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Unexpected acceptance");
    }
    public static void main(String[] args) throws Exception {
        String list = "vless://example.invalid#آزمایش\ntrojan://example.invalid\nvmess://example.invalid\nss://example.invalid";
        byte[] bytes = list.getBytes(StandardCharsets.UTF_8);
        for (String input : new String[]{list, "\ufeff"+list, Base64.getEncoder().encodeToString(bytes),
                Base64.getUrlEncoder().withoutPadding().encodeToString(bytes),
                Base64.getMimeEncoder(12, new byte[]{13,10}).encodeToString(bytes)}) {
            if (!list.equals(RayInput.normalize(input))) throw new AssertionError();
        }
        reject(() -> RayInput.normalize(""));
        reject(() -> RayInput.normalize("!broken"));
        RayInput.validate(new URL("https://example.invalid/s"));
        reject(() -> RayInput.validate(new URL("http://example.invalid/s")));
        reject(() -> RayInput.validate(new URL("https://user@example.invalid/s")));
        reject(() -> RayInput.read(new ByteArrayInputStream(new byte[4194305])));
        if (!list.equals(RayInput.read(new ByteArrayInputStream(bytes)))) throw new AssertionError();
    }
}
