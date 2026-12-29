package de.blinkt.openvpn.javan;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class SmartSelectorTest {
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        List<String> ids=Arrays.asList("open-a","open-b","open-c","ray:x/0","wg:a","warp:b","ray:x/0","ray:x/1");
        List<String> ordered=SmartSelector.order(ids);
        check(ordered.size()==7);
        check(ordered.subList(0,4).equals(Arrays.asList("open-a","ray:x/0","wg:a","warp:b")));
        ExecutorService pool=Executors.newFixedThreadPool(SmartSelector.PARALLELISM);
        ExecutorService caller=Executors.newSingleThreadExecutor();
        try{
            AtomicInteger count=new AtomicInteger(),active=new AtomicInteger(),peak=new AtomicInteger(),progress=new AtomicInteger();
            List<String> large=new ArrayList<>(ids);
            for(int i=0;i<25;i++)large.add("ray:large/"+i);
            List<SmartSelector.Ranked> result=SmartSelector.scan(large,pool,id->{
                count.incrementAndGet();int concurrent=active.incrementAndGet();peak.accumulateAndGet(concurrent,Math::max);
                try{
                    Thread.sleep(20);
                    if(id.equals("wg:a"))return new ServerLatency.Result(12,false);
                    if(id.equals("warp:b"))return new ServerLatency.Result(-1,false);
                    if(id.equals("open-c"))return new ServerLatency.Result(-1,true);
                    if(id.equals("ray:x/0"))return new ServerLatency.Result(25,true);
                    return new ServerLatency.Result(80,true);
                }finally{active.decrementAndGet();}
            },(done,total)->{check(done<=total);progress.set(done);});
            check(result.size()==32&&count.get()==32&&progress.get()==32);
            check(peak.get()>1&&peak.get()<=SmartSelector.PARALLELISM);
            check(result.get(0).id.equals("wg:a")&&result.get(1).id.equals("ray:x/0"));
            check(result.get(30).id.equals("warp:b")&&result.get(31).id.equals("open-c"));
            Set<String> tried=new HashSet<>(Arrays.asList("wg:a","ray:x/0"));
            Set<Protocol> protocols=EnumSet.of(Protocol.WIREGUARD,Protocol.V2RAY);
            check(Protocol.of(SmartSelector.next(result,tried,protocols,2).id)==Protocol.OPENVPN);
            protocols.add(Protocol.OPENVPN);check(SmartSelector.next(result,tried,protocols,3).id.equals("warp:b"));
            check(new ServerLatency.Target("Example.COM",443).equals(new ServerLatency.Target("example.com",443)));
            check(!new ServerLatency.Target("example.com",443).equals(new ServerLatency.Target("example.com",0)));
            List<String> many=new ArrayList<>(Arrays.asList("open-fast","ray:fast","wg:fast","warp:fast"));
            for(int i=0;i<60;i++)many.add("ray:slow/"+i);
            check(SmartSelector.prioritize(many,"warp:fast").get(0).equals("warp:fast"));
            long before=System.nanoTime();
            SmartSelector.Window window=SmartSelector.scanWindow(many,"warp:fast",pool,id->{
                if(id.contains("slow"))Thread.sleep(3000);else Thread.sleep(25);
                return new ServerLatency.Result(id.startsWith("wg:")?10:50,true);
            },(d,t)->{},800,200);
            check(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-before)<1800);
            check(window.ranked.size()==4&&window.ranked.get(0).id.equals("wg:fast"));
            check(window.deferred.size()==60&&window.hasPositive());
            check(window.ranked.size()+window.deferred.size()==many.size());
            SmartSelector.Window timeout=SmartSelector.scanWindow(many,null,pool,id->{Thread.sleep(3000);return null;},(d,t)->{},150,50);
            check(timeout.ranked.isEmpty()&&timeout.deferred.size()==many.size());
            CountDownLatch starting=new CountDownLatch(1),stopped=new CountDownLatch(1);
            Future<?> pending=caller.submit(()->{
                try{SmartSelector.scan(large,pool,id->{starting.countDown();Thread.sleep(5000);return null;},(d,t)->{});}
                catch(InterruptedException e){stopped.countDown();Thread.currentThread().interrupt();}
            });
            check(starting.await(1,TimeUnit.SECONDS));pending.cancel(true);check(stopped.await(2,TimeUnit.SECONDS));
        }finally{caller.shutdownNow();pool.shutdownNow();}
    }
}
