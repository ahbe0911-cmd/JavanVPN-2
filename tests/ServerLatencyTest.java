package de.blinkt.openvpn.javan;
import java.net.*;
public final class ServerLatencyTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        check(ServerLatency.parse("64 bytes from 192.0.2.1: icmp_seq=1 ttl=54 time=37.6 ms")==38);
        check(ServerLatency.parse("time<1 ms")==1);
        check(ServerLatency.parse("time=124,1 ms")==124);
        check(ServerLatency.parse("100% packet loss, time 2000ms")==-1);
        check(ServerLatency.parse("Destination Host Unreachable")==-1);
        try(ServerSocket s=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            ServerLatency.Result result=ServerLatency.measure("127.0.0.1",s.getLocalPort());
            check(result.tcp&&result.ms>0);
        }
        check(ServerLatency.measure("127.0.0.1",0).ms==-1);
    }
}

