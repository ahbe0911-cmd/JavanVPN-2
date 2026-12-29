package de.blinkt.openvpn.javan;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.regex.*;

/** Bounded, off-main-thread endpoint measurement. No external monitoring service is used. */
final class ServerLatency {
    private static final Pattern TIME=Pattern.compile("\\btime[=<]\\s*([0-9]+(?:[.,][0-9]+)?)\\s*ms\\b");
    static final int DNS_TIMEOUT_MS=900, TCP_TIMEOUT_MS=850, ICMP_TIMEOUT_MS=1250;
    private static final ExecutorService DNS=new ThreadPoolExecutor(0,12,30,TimeUnit.SECONDS,
            new SynchronousQueue<>(),r->{Thread t=new Thread(r,"javan-ping-dns");t.setDaemon(true);return t;});
    static final class Target {
        final String host; final int port;
        Target(String host,int port){this.host=host==null?"":host.trim();this.port=port;}
        @Override public boolean equals(Object other){return other instanceof Target&&port==((Target)other).port&&host.equalsIgnoreCase(((Target)other).host);}
        @Override public int hashCode(){return 31*host.toLowerCase(java.util.Locale.ROOT).hashCode()+port;}
    }
    static final class Result {
        final long ms;
        final boolean tcp;
        Result(long ms, boolean tcp){this.ms=ms;this.tcp=tcp;}
    }
    static long parse(String output){
        Matcher match=TIME.matcher(output);
        if(!match.find())return -1;
        return Math.max(1,Math.round(Double.parseDouble(match.group(1).replace(',','.'))));
    }
    private static InetAddress resolve(String host) throws Exception {
        Future<InetAddress> task=DNS.submit(()->InetAddress.getByName(host));
        try{return task.get(DNS_TIMEOUT_MS,TimeUnit.MILLISECONDS);}
        finally{task.cancel(true);}
    }
    private static long icmp(InetAddress address) throws InterruptedException {
        String binary=address instanceof Inet6Address?"/system/bin/ping6":"/system/bin/ping";
        Process process=null;
        try{
            ProcessBuilder pb=new ProcessBuilder(binary,"-n","-c","1","-W","1",address.getHostAddress());
            pb.environment().put("LC_ALL","C");
            process=pb.redirectErrorStream(true).start();
            if(!process.waitFor(ICMP_TIMEOUT_MS,TimeUnit.MILLISECONDS)||process.exitValue()!=0)return -1;
            try(BufferedReader r=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                for(String line;(line=r.readLine())!=null;){long ms=parse(line);if(ms>0)return ms;}
            }
        }catch(IOException|SecurityException ignored){}
        finally{if(process!=null)process.destroyForcibly();}
        return -1;
    }
    static Result measure(String host,int tcpPort) throws Exception {
        if(host==null||host.trim().isEmpty())throw new UnknownHostException();
        InetAddress address=resolve(host.trim());
        if(address.isAnyLocalAddress()||address.isMulticastAddress())throw new UnknownHostException();
        // TCP profiles are tested directly on their configured service port.
        // UDP/WireGuard/WARP use ICMP only; a TCP connection is not a UDP handshake.
        if(tcpPort>=1&&tcpPort<=65535){
            try(Socket socket=new Socket()){
                long start=System.nanoTime();
                socket.connect(new InetSocketAddress(address,tcpPort),TCP_TIMEOUT_MS);
                return new Result(Math.max(1,Math.round((System.nanoTime()-start)/1e6)),true);
            }catch(IOException|SecurityException ignored){return new Result(-1,true);}
        }
        return new Result(icmp(address),false);
    }
}
