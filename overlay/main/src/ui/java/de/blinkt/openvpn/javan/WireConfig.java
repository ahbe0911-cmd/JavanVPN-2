package de.blinkt.openvpn.javan;

import com.wireguard.config.Config;
import com.wireguard.config.Interface;
import java.io.*;
import java.util.Set;

final class WireConfig {
    static Config parse(InputStream in) throws Exception {
        if (in == null) throw new IOException();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        for (int n; (n = in.read(buf)) != -1;) {
            if (out.size()+n > 262144) throw new IOException();
            out.write(buf,0,n);
        }
        byte[] raw = out.toByteArray();
        int offset = raw.length >= 3 && raw[0]==-17 && raw[1]==-69 && raw[2]==-65 ? 3 : 0;
        Config config = Config.parse(new ByteArrayInputStream(raw,offset,raw.length-offset));
        Interface iface = config.getInterface();
        if (iface.getAddresses().isEmpty() || config.getPeers().stream().noneMatch(
                p -> p.getEndpoint().isPresent() && !p.getAllowedIps().isEmpty())) throw new IOException();
        // Keep the dashboard authoritative. Never silently discard a profile's routing policy.
        if (!iface.getIncludedApplications().isEmpty() || !iface.getExcludedApplications().isEmpty())
            throw new AppPolicyConflict();
        return config;
    }
    static final class AppPolicyConflict extends IOException {}

    static Config withPolicy(Config config, Set<String> direct) throws Exception {
        Interface i = config.getInterface();
        Interface.Builder b = new Interface.Builder().setKeyPair(i.getKeyPair())
                .addAddresses(i.getAddresses()).addDnsServers(i.getDnsServers())
                .addDnsSearchDomains(i.getDnsSearchDomains()).excludeApplications(direct);
        if (i.getMtu().isPresent()) b.setMtu(i.getMtu().get());
        if (i.getListenPort().isPresent()) b.setListenPort(i.getListenPort().get());
        return new Config.Builder().setInterface(b.build()).addPeers(config.getPeers()).build();
    }
}

