package io.github.adkiller.core;

/** One anonymous worker measurement. Relative durations only; never used for deadline/action decisions.
 * Wall time includes CPU and scheduling/GC effects. CPU is the current worker thread, not process CPU.
 * No image, package, target, coordinates, absolute clocks, persistence or aggregation. */
public final class WorkTiming {
    public final long wallNanos,cpuNanos;
    private WorkTiming(long wallNanos,long cpuNanos){this.wallNanos=wallNanos;this.cpuNanos=cpuNanos;}
    public static WorkTiming between(long wallStart,long wallEnd,long cpuStart,long cpuEnd){
        long wall=wallEnd-wallStart,cpu=cpuEnd-cpuStart;
        // Subtraction overflow or reversed counters is unknown, never zero/fast success.
        if(wallEnd<wallStart || wall<0)wall=-1;
        if(cpuStart<0 || cpuEnd<cpuStart || cpu<0)cpu=-1;
        return new WorkTiming(wall,cpu);
    }
    /** Stable content-free diagnostic tokens; no interpretation as a timeout cause or success. */
    public String diagnostic(){return "wallNs="+wallNanos+" threadCpuNs="+cpuNanos;}
}
