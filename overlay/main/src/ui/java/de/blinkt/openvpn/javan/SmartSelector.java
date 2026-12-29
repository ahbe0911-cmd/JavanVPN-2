package de.blinkt.openvpn.javan;

import java.util.*;
import java.util.concurrent.*;

/** Deterministic, cancellable ranking of every configured account. No tunnel is opened here. */
final class SmartSelector {
    static final int PARALLELISM=8, MAX_ATTEMPTS=5;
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
        ranked.sort(Comparator.comparingInt(Ranked::confidence).thenComparingLong(Ranked::delay).thenComparingInt(r->r.ordinal));
        return ranked;
    }
}
