package de.blinkt.openvpn.javan;

/** WARP profiles use the existing WireGuard engine, but are never mixed with ordinary profiles. */
enum Protocol {
    OPENVPN("OpenVPN", ""), WIREGUARD("WireGuard", "wg:"), WARP("WARP", "warp:");
    final String label, prefix;
    Protocol(String label, String prefix){this.label=label;this.prefix=prefix;}
    boolean encrypted(){return this!=OPENVPN;}
    static Protocol of(String id){
        if(id!=null && id.startsWith(WARP.prefix))return WARP;
        if(id!=null && id.startsWith(WIREGUARD.prefix))return WIREGUARD;
        return OPENVPN;
    }
    static Protocol restore(String name, boolean legacyWire, String selectedId){
        if(name!=null)try{return valueOf(name);}catch(IllegalArgumentException ignored){}
        return legacyWire?WIREGUARD:of(selectedId);
    }
}
