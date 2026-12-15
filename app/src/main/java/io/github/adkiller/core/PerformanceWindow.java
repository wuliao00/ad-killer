package io.github.adkiller.core;

import java.util.*;
import org.json.*;

/** Anonymous in-memory bounded diagnostics. CPU excludes Binder wait; wall time includes it. No app IDs/text/images.
 * A diagnostic sink only: snapshots and display must never authorize or schedule work. */
public final class PerformanceWindow {
    public static final int CAPACITY=256;
    private final long[] cpu=new long[CAPACITY],wall=new long[CAPACITY];
    private final int[] tier=new int[CAPACITY];
    private int size,next;
    private long memoHits;
    private long totalNodes,totalQueries,totalEvents,totalRejected;
    public synchronized void record(long cpuNanos,long wallNanos,int lastTier,int nodes,int queries,long events,long rejected) {
        record(cpuNanos,wallNanos,lastTier,nodes,queries,events,rejected,false);
    }
    public synchronized void record(long cpuNanos,long wallNanos,int lastTier,int nodes,int queries,long events,long rejected,boolean memoHit) {
        if(cpuNanos<0 || wallNanos<0 || lastTier<1 || lastTier>6 || nodes<0 || queries<0 || events<0 || rejected<0)return;
        if(memoHit)memoHits++;
        cpu[next]=cpuNanos;wall[next]=wallNanos;tier[next]=lastTier;next=(next+1)%CAPACITY;size=Math.min(CAPACITY,size+1);
        totalNodes+=nodes;totalQueries+=queries;totalEvents=Math.max(totalEvents,events);totalRejected=Math.max(totalRejected,rejected);
    }
    public synchronized void clear(){size=next=0;totalNodes=totalQueries=totalEvents=totalRejected=memoHits=0;}
    /** One lock covers ring summaries AND cumulative counters; the detached result contains no samples. */
    public synchronized Snapshot snapshot(){
        List<Path> paths=new ArrayList<>();
        for(int stage=1;stage<=6;stage++){
            long[] c=new long[size],w=new long[size];int count=0;
            for(int i=0;i<size;i++)if(tier[i]==stage){c[count]=cpu[i];w[count++]=wall[i];}
            Arrays.sort(c,0,count);Arrays.sort(w,0,count);
            paths.add(new Path(stage,count,quantile(c,count,50),quantile(c,count,95),quantile(w,count,50),quantile(w,count,95)));
        }
        return new Snapshot(size,totalEvents,totalRejected,totalNodes,totalQueries,memoHits,paths);
    }
    /** Existing machine diagnostic schema retained for callers/tests; no localized text on this boundary. */
    public JSONObject json() throws JSONException {return snapshot().json();}
    private static Double quantile(long[] sorted,int count,int percent) {
        return count==0?null:sorted[Math.max(0,(count*percent+99)/100-1)]/1000000.0;
    }
    public static final class Path {
        public final int tier,samples;
        public final Double cpuP50Ms,cpuP95Ms,wallP50Ms,wallP95Ms;
        private Path(int tier,int samples,Double c50,Double c95,Double w50,Double w95){
            this.tier=tier;this.samples=samples;cpuP50Ms=c50;cpuP95Ms=c95;wallP50Ms=w50;wallP95Ms=w95;
        }
        public JSONObject json()throws JSONException{
            return new JSONObject().put("tier",tier).put("samples",samples).put("cpuP50Ms",value(cpuP50Ms)).put("cpuP95Ms",value(cpuP95Ms))
                    .put("wallP50Ms",value(wallP50Ms)).put("wallP95Ms",value(wallP95Ms));
        }
        private static Object value(Double value){return value==null?JSONObject.NULL:value;}
    }
    public static final class Snapshot {
        public final int samples;
        /** Since last clear, not restricted to the last 256 samples. Event values are high-water marks at a pass. */
        public final long eventCountAtLastPass,rejectedAtLastPass,nodesObserved,queries,memoHits;
        public final List<Path> paths;
        private Snapshot(int samples,long events,long rejected,long nodes,long queries,long memoHits,List<Path> paths){
            this.samples=samples;eventCountAtLastPass=events;rejectedAtLastPass=rejected;nodesObserved=nodes;this.queries=queries;this.memoHits=memoHits;
            this.paths=Collections.unmodifiableList(new ArrayList<>(paths));
        }
        public JSONObject json()throws JSONException{
            JSONArray stages=new JSONArray();for(Path path:paths)stages.put(path.json());
            return new JSONObject().put("capacity",CAPACITY).put("samples",samples).put("eventCountAtLastPass",eventCountAtLastPass)
                    .put("rejectedAtLastPass",rejectedAtLastPass).put("nodesObserved",nodesObserved).put("queries",queries).put("memoHits",memoHits)
                    .put("timingScope","whole-pass-grouped-by-last-tier").put("counterScope","main-cascade-excludes-reference-trees-scene-helpers-and-revalidation")
                    .put("paths",stages).put("visualStatus","not-connected").put("batteryStatus","not-measured");
        }
    }
}
