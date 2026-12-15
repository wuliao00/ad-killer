package io.github.adkiller.core;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.*;

public final class ComponentPerformanceWindowTest {
    private RoiComponents.Result result(boolean complete){
        RoiTemplate.Pixels pixels=new RoiTemplate.Pixels(){
            public int width(){return 1;}public int height(){return 1;}public int argb(int x,int y){return 0xff808080;}
        };
        long[] clock={0};
        return RoiComponents.analyze(pixels,new RoiTemplate.Roi(0,0,1,1),complete
                ?new RoiTemplate.Budget(1000000,150000000L,()->0L):new RoiTemplate.Budget(1000000,1,()->clock[0]++));
    }
    private WorkTiming timing(long wallMs,long cpuMs){return WorkTiming.between(0,wallMs*1000000L,0,cpuMs*1000000L);}
    @Test public void emptyIsUnknownNotZeroOrBatterySuccess()throws Exception{
        ComponentPerformanceWindow.Snapshot s=new ComponentPerformanceWindow().snapshot();
        assertEquals(0,s.all.samples);assertNull(s.all.wallP50Ms);assertNull(s.all.cpuP95Ms);
        JSONObject json=s.json();assertTrue(json.getJSONObject("all").isNull("wallP50Ms"));
        assertEquals("manual-components-v1",json.getString("schema"));assertEquals("not-connected",json.getString("automaticVisionStatus"));
        assertEquals("not-measured",json.getString("batteryStatus"));assertEquals(128,json.getInt("capacity"));
    }
    @Test public void timeAndUnavailableRemainInAllAndIncompletePercentiles()throws Exception{
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();RoiComponents.Result success=result(true),timeout=result(false);
        assertTrue(success.complete());assertEquals(RoiComponents.Failure.TIME,timeout.failure);
        w.record(timing(1,0),success,true);w.record(timing(200,5),timeout,true);
        w.record(WorkTiming.between(0,300000000L,-1,-1),null,false);
        ComponentPerformanceWindow.Snapshot s=w.snapshot();
        assertEquals(3,s.all.samples);assertEquals(1,s.complete.samples);assertEquals(2,s.incomplete.samples);
        assertEquals(300,s.all.wallP95Ms,0);assertEquals(300,s.incomplete.wallP95Ms,0);assertEquals(1,s.complete.wallP95Ms,0);
        assertEquals(3,s.all.wallSamples);assertEquals(2,s.all.cpuSamples);assertEquals(5,s.all.cpuP95Ms,0);
        assertEquals(1,s.unavailable);assertEquals(Integer.valueOf(1),s.outcomes.get(RoiComponents.Failure.TIME));
        assertEquals(2,s.callbackEligible);assertEquals(1,s.json().getInt("notCallbackEligibleAtWorkerEnd"));
    }
    @Test public void nearestRankUsesEachValidClockIndependently(){
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();RoiComponents.Result success=result(true);
        for(int i=1;i<=20;i++)w.record(timing(i,21-i),success,true);
        ComponentPerformanceWindow.Summary s=w.snapshot().all;
        assertEquals(10,s.wallP50Ms,0);assertEquals(19,s.wallP95Ms,0);assertEquals(10,s.cpuP50Ms,0);assertEquals(19,s.cpuP95Ms,0);
    }
    @Test public void ringEvictsOldOutliersAndTheirCountersNotJustDurations(){
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();w.record(timing(10000,10000),result(false),false);
        RoiComponents.Result success=result(true);
        for(int i=0;i<128;i++)w.record(timing(1,1),success,true);
        ComponentPerformanceWindow.Snapshot s=w.snapshot();
        assertEquals(128,s.all.samples);assertEquals(128,s.complete.samples);assertEquals(0,s.incomplete.samples);
        assertEquals(128,s.callbackEligible);assertEquals(Integer.valueOf(0),s.outcomes.get(RoiComponents.Failure.TIME));
        assertEquals(1,s.all.wallP95Ms,0);assertEquals(1,s.all.cpuP95Ms,0);
    }
    @Test public void snapshotAndJsonAreDetachedFromFutureWritesAndCallerMutation()throws Exception{
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();w.record(timing(2,1),result(true),true);
        ComponentPerformanceWindow.Snapshot snapshot=w.snapshot();JSONObject json=snapshot.json();
        json.getJSONObject("all").put("samples",900);w.record(timing(400,5),result(false),false);
        assertEquals(1,snapshot.all.samples);assertEquals(2,snapshot.json().getJSONObject("all").getDouble("wallP95Ms"),0);
        try{snapshot.outcomes.put(RoiComponents.Failure.TIME,100);fail();}catch(UnsupportedOperationException expected){}
        try{snapshot.phases.clear();fail();}catch(UnsupportedOperationException expected){}
        assertEquals(2,w.snapshot().all.samples);
    }
    @Test public void clearResetsEveryCounterWithoutMutatingAnExistingSnapshot(){
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();w.record(timing(200,3),result(false),false);w.record(null,null,true);
        ComponentPerformanceWindow.Snapshot before=w.snapshot();w.clear();ComponentPerformanceWindow.Snapshot after=w.snapshot();
        assertEquals(2,before.all.samples);assertEquals(0,after.all.samples);assertEquals(0,after.callbackEligible);assertEquals(0,after.unavailable);
        assertNull(after.all.wallP95Ms);assertNull(after.all.cpuP95Ms);
        for(int n:after.outcomes.values())assertEquals(0,n);for(int n:after.phases.values())assertEquals(0,n);
    }
    @Test public void missingClockStaysUnknownAndZeroDurationRemainsAValidObservation(){
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();RoiComponents.Result success=result(true);
        w.record(WorkTiming.between(5,4,-1,-1),success,true);w.record(null,null,false);
        ComponentPerformanceWindow.Snapshot unknown=w.snapshot();assertEquals(2,unknown.all.samples);
        assertEquals(0,unknown.all.wallSamples);assertEquals(0,unknown.all.cpuSamples);assertNull(unknown.all.wallP50Ms);
        w.record(WorkTiming.between(1,1,2,2),success,true);ComponentPerformanceWindow.Snapshot known=w.snapshot();
        assertEquals(3,known.all.samples);assertEquals(1,known.all.wallSamples);assertEquals(0,known.all.wallP95Ms,0);
    }
    @Test public void resultPhaseAndCallbackEligibilityAreIndependentOfKernelSuccess(){
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();RoiComponents.Result success=result(true),timeout=result(false);
        w.record(timing(1,1),success,false);w.record(timing(200,2),timeout,true);
        ComponentPerformanceWindow.Snapshot s=w.snapshot();assertEquals(1,s.complete.samples);assertEquals(1,s.incomplete.samples);
        assertEquals(1,s.callbackEligible);assertEquals(Integer.valueOf(1),s.phases.get(RoiComponents.Stage.COMPLETE));
        assertEquals(Integer.valueOf(1),s.phases.get(RoiComponents.Stage.VALIDATE));
        assertTrue(success.complete());assertFalse(timeout.complete());
    }
    @Test public void reportContainsOnlyFixedAnonymousKeysAndScalarAggregates()throws Exception{
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();w.record(timing(1,1),result(true),true);
        JSONObject json=w.snapshot().json();Set<String> keys=new HashSet<>();Iterator<String> it=json.keys();while(it.hasNext())keys.add(it.next());
        assertEquals(new HashSet<>(Arrays.asList("schema","capacity","scope","retention","measurement","quantile","all","complete","incomplete",
                "outcomes","phases","unavailable","callbackEligibleAtWorkerEnd","notCallbackEligibleAtWorkerEnd","automaticVisionStatus","batteryStatus")),keys);
        String raw=json.toString();for(String forbidden:Arrays.asList("com.example","bitmap","coordinate","text=","capturedAt","viewId"))assertFalse(forbidden,raw.contains(forbidden));
    }
    @Test public void concurrentRecordsAndSnapshotsStayBoundedAndConsistent()throws Exception{
        ComponentPerformanceWindow w=new ComponentPerformanceWindow();RoiComponents.Result success=result(true),timeout=result(false);
        ExecutorService pool=Executors.newFixedThreadPool(2);List<Future<?>> tasks=new ArrayList<>();
        try{
            for(int worker=0;worker<2;worker++){final int n=worker;tasks.add(pool.submit(()->{
                for(int i=0;i<1000;i++){
                    w.record(timing(i+1,1),n==0?success:timeout,n==0);
                    ComponentPerformanceWindow.Snapshot s=w.snapshot();assertTrue(s.all.samples<=128);
                    assertEquals(s.all.samples,s.complete.samples+s.incomplete.samples);
                    int outcomes=s.unavailable;for(int count:s.outcomes.values())outcomes+=count;assertEquals(s.all.samples,outcomes);
                }
            }));}
            for(Future<?> task:tasks)task.get(10,TimeUnit.SECONDS);
            assertEquals(128,w.snapshot().all.samples);
        }finally{pool.shutdownNow();}
    }
}
