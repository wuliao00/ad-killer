package io.github.adkiller.core;

import java.util.*;
import org.json.*;

/** Last 128 explicitly requested component worker observations, including failures and revoked work.
 * Primitive anonymous durations/enums only: no bitmap, node, ROI, package, clock or rule references.
 * A diagnostic sink only; never consulted by a deadline, authorization or action decision. */
public final class ComponentPerformanceWindow {
    public static final int CAPACITY=128;
    private static final RoiComponents.Failure[] FAILURES=RoiComponents.Failure.values();
    private static final RoiComponents.Stage[] STAGES=RoiComponents.Stage.values();
    private final long[] wall=new long[CAPACITY],cpu=new long[CAPACITY];
    private final byte[] failures=new byte[CAPACITY],stages=new byte[CAPACITY];
    private final boolean[] eligible=new boolean[CAPACITY];
    private int size,next;

    public synchronized void record(WorkTiming timing,RoiComponents.Result result,boolean callbackEligible){
        wall[next]=timing==null?-1:timing.wallNanos;cpu[next]=timing==null?-1:timing.cpuNanos;
        failures[next]=(byte)(result==null?-1:result.failure.ordinal());
        stages[next]=(byte)(result==null?-1:result.stage.ordinal());eligible[next]=callbackEligible;
        next=(next+1)%CAPACITY;size=Math.min(CAPACITY,size+1);
    }
    public synchronized void clear(){
        Arrays.fill(wall,0);Arrays.fill(cpu,0);Arrays.fill(failures,(byte)0);
        Arrays.fill(stages,(byte)0);Arrays.fill(eligible,false);size=next=0;
    }
    public synchronized Snapshot snapshot(){
        EnumMap<RoiComponents.Failure,Integer> outcomes=new EnumMap<>(RoiComponents.Failure.class);
        EnumMap<RoiComponents.Stage,Integer> phases=new EnumMap<>(RoiComponents.Stage.class);
        for(RoiComponents.Failure f:FAILURES)outcomes.put(f,0);
        for(RoiComponents.Stage s:STAGES)phases.put(s,0);
        int unavailable=0,callbackEligible=0;
        for(int i=0;i<size;i++){
            if(failures[i]<0)unavailable++;
            else {RoiComponents.Failure f=FAILURES[failures[i]];outcomes.put(f,outcomes.get(f)+1);}
            if(stages[i]>=0){RoiComponents.Stage s=STAGES[stages[i]];phases.put(s,phases.get(s)+1);}
            if(eligible[i])callbackEligible++;
        }
        return new Snapshot(summary(0),summary(1),summary(2),outcomes,phases,unavailable,callbackEligible);
    }
    private Summary summary(int filter){
        long[] w=new long[size],c=new long[size];int samples=0,wc=0,cc=0;
        for(int i=0;i<size;i++){
            boolean complete=failures[i]==RoiComponents.Failure.NONE.ordinal();
            if(filter==1 && !complete || filter==2 && complete)continue;
            samples++;
            if(wall[i]>=0)w[wc++]=wall[i];if(cpu[i]>=0)c[cc++]=cpu[i];
        }
        Arrays.sort(w,0,wc);Arrays.sort(c,0,cc);
        return new Summary(samples,wc,cc,quantile(w,wc,50),quantile(w,wc,95),quantile(c,cc,50),quantile(c,cc,95));
    }
    private static Double quantile(long[] sorted,int count,int percent){
        return count==0?null:sorted[(count*percent+99)/100-1]/1000000.0;
    }
    public static final class Summary {
        public final int samples,wallSamples,cpuSamples;
        public final Double wallP50Ms,wallP95Ms,cpuP50Ms,cpuP95Ms;
        private Summary(int samples,int wallSamples,int cpuSamples,Double w50,Double w95,Double c50,Double c95){
            this.samples=samples;this.wallSamples=wallSamples;this.cpuSamples=cpuSamples;
            wallP50Ms=w50;wallP95Ms=w95;cpuP50Ms=c50;cpuP95Ms=c95;
        }
        public JSONObject json()throws JSONException{
            return new JSONObject().put("samples",samples).put("wallSamples",wallSamples).put("threadCpuSamples",cpuSamples)
                    .put("wallP50Ms",wallP50Ms==null?JSONObject.NULL:wallP50Ms).put("wallP95Ms",wallP95Ms==null?JSONObject.NULL:wallP95Ms)
                    .put("threadCpuP50Ms",cpuP50Ms==null?JSONObject.NULL:cpuP50Ms).put("threadCpuP95Ms",cpuP95Ms==null?JSONObject.NULL:cpuP95Ms);
        }
    }
    public static final class Snapshot {
        public final Summary all,complete,incomplete;
        public final Map<RoiComponents.Failure,Integer> outcomes;
        public final Map<RoiComponents.Stage,Integer> phases;
        public final int unavailable,callbackEligible;
        private Snapshot(Summary all,Summary complete,Summary incomplete,EnumMap<RoiComponents.Failure,Integer> outcomes,
                EnumMap<RoiComponents.Stage,Integer> phases,int unavailable,int callbackEligible){
            this.all=all;this.complete=complete;this.incomplete=incomplete;this.outcomes=Collections.unmodifiableMap(outcomes);
            this.phases=Collections.unmodifiableMap(phases);this.unavailable=unavailable;this.callbackEligible=callbackEligible;
        }
        public JSONObject json()throws JSONException{
            JSONObject failures=new JSONObject(),stages=new JSONObject();
            for(Map.Entry<RoiComponents.Failure,Integer> entry:outcomes.entrySet())failures.put(entry.getKey().name(),entry.getValue());
            for(Map.Entry<RoiComponents.Stage,Integer> entry:phases.entrySet())stages.put(entry.getKey().name(),entry.getValue());
            return new JSONObject().put("schema","manual-components-v1").put("capacity",CAPACITY)
                    .put("scope","explicit-manual-component-workers-in-this-process").put("retention","last-128-until-clear-or-process-exit")
                    .put("measurement","worker-validation-through-kernel-return-excludes-ui-and-queue")
                    .put("quantile","nearest-rank-per-valid-clock-including-incomplete")
                    .put("all",all.json()).put("complete",complete.json()).put("incomplete",incomplete.json())
                    .put("outcomes",failures).put("phases",stages).put("unavailable",unavailable)
                    .put("callbackEligibleAtWorkerEnd",callbackEligible).put("notCallbackEligibleAtWorkerEnd",all.samples-callbackEligible)
                    .put("automaticVisionStatus","not-connected").put("batteryStatus","not-measured");
        }
    }
}
