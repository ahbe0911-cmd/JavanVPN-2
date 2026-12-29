package de.blinkt.openvpn.javan;

import com.wireguard.config.Config;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class WireConfigTest {
    private static final String KEY="AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAE=";
    private static final String SAMPLE="[Interface]\nPrivateKey = "+KEY+
            "\nAddress = 10.1.2.3/32\nDNS = 1.1.1.1\nMTU = 1320\nListenPort = 55000\n"+
            "[Peer]\nPublicKey = "+KEY+"\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = 192.0.2.1:51820\n";
    private Config parse(String s) throws Exception {
        return WireConfig.parse(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));
    }
    @Test public void splitAndRoundTrip() throws Exception {
        Config original=parse("\ufeff"+SAMPLE);
        Config c=WireConfig.withPolicy(parse(original.toWgQuickString()),Collections.singleton("ir.example"));
        assertEquals(original.getPeers(),c.getPeers());
        assertEquals(original.getInterface().getAddresses(),c.getInterface().getAddresses());
        assertEquals(original.getInterface().getDnsServers(),c.getInterface().getDnsServers());
        assertEquals(original.getInterface().getMtu(),c.getInterface().getMtu());
        assertEquals(original.getInterface().getListenPort(),c.getInterface().getListenPort());
        assertEquals(Collections.singleton("ir.example"),c.getInterface().getExcludedApplications());
        assertTrue(original.getInterface().getExcludedApplications().isEmpty());
    }
    @Test(expected=WireConfig.AppPolicyConflict.class) public void rejectConflict() throws Exception {
        parse(SAMPLE.replace("[Peer]","ExcludedApplications = ir.example\n[Peer]"));
    }
    @Test(expected=IOException.class) public void requireEndpoint() throws Exception {
        parse(SAMPLE.substring(0,SAMPLE.indexOf("Endpoint")));
    }
    @Test(expected=IOException.class) public void sizeLimit() throws Exception {
        WireConfig.parse(new ByteArrayInputStream(new byte[262145]));
    }
}

