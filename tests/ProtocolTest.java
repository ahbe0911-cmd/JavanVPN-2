package de.blinkt.openvpn.javan;
public final class ProtocolTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        check(Protocol.values().length==4);
        check(Protocol.of("ray:abc/0")==Protocol.V2RAY);
        check(!Protocol.V2RAY.encrypted());
        check(Protocol.restore(null,false,"ray:abc/0")==Protocol.V2RAY);
        check(Protocol.of("wg:abc")==Protocol.WIREGUARD);
        check(Protocol.of("warp:abc")==Protocol.WARP);
        check(Protocol.of("uuid")==Protocol.OPENVPN);
        check(Protocol.of("data.warp:abc")==Protocol.OPENVPN);
        check(Protocol.restore(null,true,null)==Protocol.WIREGUARD);
        check(Protocol.restore("WARP",false,"wg:abc")==Protocol.WARP);
        check(Protocol.restore(null,false,"warp:abc")==Protocol.WARP);
    }
}
