package io.github.adkiller.core;

import java.util.Arrays;
import org.json.*;

/** Anonymous in-memory bounded diagnostics. CPU excludes Binder wait; wall time includes it. No app IDs/text/images. */
public final class PerformanceWindow {
    private static final int CAPACITY=256;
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
    public synchronized JSONObject json() throws JSONException {
        JSONObject o=new JSONObject().put("capacity",CAPACITY).put("samples",size).put("eventCountAtLastPass",totalEvents)
                .put("rejectedAtLastPass",totalRejected).put("nodesObserved",totalNodes).put("queries",totalQueries).put("memoHits",memoHits).put("timingScope","whole-pass-grouped-by-last-tier").put("counterScope","main-cascade-excludes-reference-trees-scene-helpers-and-revalidation");
        JSONArray stages=new JSONArray();
        for(int stage=1;stage<=6;stage++){
            long[] c=new long[size],w=new long[size];int count=0;
            for(int i=0;i<size;i++)if(tier[i]==stage){c[count]=cpu[i];w[count++]=wall[i];}
            Arrays.sort(c,0,count);Arrays.sort(w,0,count);
            stages.put(new JSONObject().put("tier",stage).put("samples",count).put("cpuP50Ms",quantile(c,count,50)).put("cpuP95Ms",quantile(c,count,95))
                    .put("wallP50Ms",quantile(w,count,50)).put("wallP95Ms",quantile(w,count,95)));
        }
        return o.put("paths",stages).put("visualStatus","not-connected").put("batteryStatus","not-measured");
    }
    private static Object quantile(long[] sorted,int count,int percent) {
        return count==0?JSONObject.NULL:sorted[Math.max(0,(count*percent+99)/100-1)]/1000000.0;
    }
}
