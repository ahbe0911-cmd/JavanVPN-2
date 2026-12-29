package de.blinkt.openvpn.javan;

import java.util.*;
import java.util.concurrent.*;

/** Deterministic, cancellable ranking of every configured account. No tunnel is opened here. */
final class SmartSelector {
    static final int PARALLELISM=12, MAX_ATTEMPTS=5, FAST_WINDOW_MS=3000, EARLY_WINDOW_MS=900, MAX_SCAN_ROUNDS=3;
    interface Probe { ServerLatency.Result measure(String id) throws Exception; }
    interface Progress { void update(int done,int total); }
    static final class Ranked {
        final String id;
        final ServerLatency.Result sample;
        final int ordinal;
        Ranked(String id,ServerLatency.Result sample,int ordinal){this.id=id;this.sample=sample;this.ordinal=ordinal;}
        int confidence(){return sample!=null&&sample.ms>0?0:sample!=null&&sample.tcp?2:1;}
        long delay(){return confidence()==0?sample.ms:Long.MAX_VALUE;}
    }
    // Round robin across protocols so large subscriptions cannot starve the other types.
    static List<String> order(Collection<String> ids){
        Map<Protocol,ArrayDeque<String>> queues=new EnumMap<>(Protocol.class);
        for(Protocol p:Protocol.values())queues.put(p,new ArrayDeque<>());
        for(String id:new LinkedHashSet<>(ids))if(id!=null&&!id.isEmpty())queues.get(Protocol.of(id)).add(id);
        List<String> ordered=new ArrayList<>();
        boolean more;
        do{
            more=false;
            for(Protocol p:Protocol.values()){String id=queues.get(p).poll();if(id!=null){ordered.add(id);more=true;}}
        }while(more);
        return ordered;
    }
    static List<String> prioritize(Collection<String> ids,String preferred){
        List<String> ordered=order(ids);
        if(preferred!=null&&ordered.remove(preferred))ordered.add(0,preferred);
        return ordered;
    }
    static void sort(List<Ranked> ranked){
        ranked.sort(Comparator.comparingInt(Ranked::confidence).thenComparingLong(Ranked::delay).thenComparingInt(r->r.ordinal));
    }
    static final class Window {
        final List<Ranked> ranked;final List<String> deferred;
        Window(List<Ranked> ranked,List<String> deferred){this.ranked=ranked;this.deferred=deferred;}
        boolean hasPositive(){return ranked.stream().anyMatch(r->r.confidence()==0);}
    }
    /**
     * Probe a protocol-interleaved window without waiting for a massive subscription.
     * Always retain completed samples and every unmeasured ID for later fallback.
     */
    static Window scanFast(Collection<String> ids,String preferred,ExecutorService pool,Probe probe,Progress progress)
            throws InterruptedException {
        return scanWindow(ids,preferred,pool,probe,progress,FAST_WINDOW_MS,EARLY_WINDOW_MS);
    }
    static Window scanWindow(Collection<String> ids,String preferred,ExecutorService pool,Probe probe,Progress progress,
                             int budgetMs,int earlyMs) throws InterruptedException {
        List<String> ordered=prioritize(ids,preferred);
        List<Future<Ranked>> futures=new ArrayList<>();
        CompletionService<Ranked> completion=new ExecutorCompletionService<>(pool);
        List<Ranked> ranked=new ArrayList<>();
        Set<String> measured=new HashSet<>();
        EnumSet<Protocol> wanted=EnumSet.noneOf(Protocol.class),covered=EnumSet.noneOf(Protocol.class);
        for(String id:ordered)wanted.add(Protocol.of(id));
        int submitted=0,finished=0,positive=0;
        long start=System.nanoTime(),deadline=start+TimeUnit.MILLISECONDS.toNanos(budgetMs),
                early=start+TimeUnit.MILLISECONDS.toNanos(earlyMs);
        try{
            while(finished<ordered.size()){
                long now=System.nanoTime();
                if(now>=deadline)break;
                if(now>=early&&positive>0&&covered.containsAll(wanted)&&ordered.size()>PARALLELISM)break;
                while(submitted<ordered.size()&&submitted-finished<PARALLELISM){
                    final int index=submitted++;final String id=ordered.get(index);
                    futures.add(completion.submit(()->{
                        ServerLatency.Result result=null;
                        try{result=probe.measure(id);}catch(InterruptedException e){Thread.currentThread().interrupt();throw e;}
                        catch(Exception|LinkageError ignored){}
                        return new Ranked(id,result,index);
                    }));
                }
                // Wake at the early cutoff even when a few UDP/DNS probes are still running.
                long until=deadline-System.nanoTime();
                if(positive>0&&covered.containsAll(wanted)&&ordered.size()>PARALLELISM&&System.nanoTime()<early)
                    until=Math.min(until,Math.max(1,early-System.nanoTime()));
                Future<Ranked> f=completion.poll(Math.max(1,until),TimeUnit.NANOSECONDS);
                if(f==null)continue;
                Ranked item;
                try{item=f.get();}catch(ExecutionException e){if(e.getCause() instanceof InterruptedException)throw new InterruptedException();throw new IllegalStateException(e);}
                ranked.add(item);measured.add(item.id);covered.add(Protocol.of(item.id));if(item.confidence()==0)positive++;
                finished++;progress.update(finished,ordered.size());
            }
            // Drain everything already completed at the cutoff without extending it.
            for(Future<Ranked> ready;(ready=completion.poll())!=null;){
                try{Ranked item=ready.get();if(measured.add(item.id)){ranked.add(item);progress.update(++finished,ordered.size());}}
                catch(ExecutionException ignored){}
            }
        }finally{for(Future<?> f:futures)if(!f.isDone())f.cancel(true);}
        List<String> deferred=new ArrayList<>();for(String id:ordered)if(!measured.contains(id))deferred.add(id);
        sort(ranked);return new Window(ranked,deferred);
    }
    // After the two best endpoint choices, cover every available protocol before retrying one.
    static Ranked next(List<Ranked> ranking,Set<String> tried,Set<Protocol> triedProtocols,int attempts){
        Ranked best=null;
        for(Ranked item:ranking){
            if(tried.contains(item.id))continue;
            if(best==null)best=item;
            if(attempts>=2&&!triedProtocols.contains(Protocol.of(item.id)))return item;
        }
        return best;
    }
    static List<Ranked> scan(Collection<String> ids,ExecutorService pool,Probe probe,Progress progress)
            throws InterruptedException {
        List<String> ordered=order(ids);
        List<Future<Ranked>> futures=new ArrayList<>();
        CompletionService<Ranked> completion=new ExecutorCompletionService<>(pool);
        List<Ranked> ranked=new ArrayList<>();
        int submitted=0,finished=0;
        try{
            while(finished<ordered.size()){
                while(submitted<ordered.size()&&submitted-finished<PARALLELISM){
                    final int index=submitted++;
                    final String id=ordered.get(index);
                    futures.add(completion.submit(()->{
                        ServerLatency.Result result=null;
                        try {result=probe.measure(id);}catch(InterruptedException e){Thread.currentThread().interrupt();throw e;}
                        catch(Exception|LinkageError ignored){}
                        return new Ranked(id,result,index);
                    }));
                }
                Future<Ranked> complete=completion.take();
                try{ranked.add(complete.get());}
                catch(ExecutionException e){if(e.getCause() instanceof InterruptedException)throw new InterruptedException();throw new IllegalStateException(e);}
                finished++;progress.update(finished,ordered.size());
            }
        }finally{
            for(Future<?> f:futures)if(!f.isDone())f.cancel(true);
        }
        // A missing ICMP response is inconclusive for UDP; do not discard those accounts.
        sort(ranked);
        return ranked;
    }
}
