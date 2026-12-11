package io.github.adkiller.core;

/** Anonymous diagnostic brackets only. Never used to decide budgets, results or authorization.
 * Scheduler values are thread-local ns/counts; ART counters are process-wide count/ms, not proof
 * of an individual worker's GC pause. Unknown/reset/overflow remains -1, never a fabricated zero.
 */
public final class WorkerRuntimeCounters {
    public static final WorkerRuntimeCounters UNKNOWN=new WorkerRuntimeCounters(-1,-1,-1,-1,-1,-1,-1);
    public final long runNanos,queueWaitNanos,slices,gcCount,gcMillis,blockingGcCount,blockingGcMillis;
    public WorkerRuntimeCounters(long runNanos,long queueWaitNanos,long slices,long gcCount,long gcMillis,long blockingGcCount,long blockingGcMillis){
        this.runNanos=valid(runNanos);this.queueWaitNanos=valid(queueWaitNanos);this.slices=valid(slices);
        this.gcCount=valid(gcCount);this.gcMillis=valid(gcMillis);
        this.blockingGcCount=valid(blockingGcCount);this.blockingGcMillis=valid(blockingGcMillis);
    }
    private static long valid(long value){return value<0?-1:value;}
    private static long difference(long before,long after){return before<0 || after<before?-1:after-before;}
    public static WorkerRuntimeCounters between(WorkerRuntimeCounters before,WorkerRuntimeCounters after){
        if(before==null || after==null)return UNKNOWN;
        return new WorkerRuntimeCounters(difference(before.runNanos,after.runNanos),difference(before.queueWaitNanos,after.queueWaitNanos),
                difference(before.slices,after.slices),difference(before.gcCount,after.gcCount),difference(before.gcMillis,after.gcMillis),
                difference(before.blockingGcCount,after.blockingGcCount),difference(before.blockingGcMillis,after.blockingGcMillis));
    }
    public String diagnostic(){return "runtimeBasis=debug-brackets-not-kernel-phase schedRunNs="+runNanos+" schedQueueWaitNs="+queueWaitNanos
            +" schedSlices="+slices+" processGcCount="+gcCount+" processGcMs="+gcMillis
            +" processBlockingGcCount="+blockingGcCount+" processBlockingGcMs="+blockingGcMillis;}
}
