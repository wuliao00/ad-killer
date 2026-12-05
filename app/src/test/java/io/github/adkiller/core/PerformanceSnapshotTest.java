package io.github.adkiller.core;

import org.json.*;
import org.junit.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Independent ring oracle and schema contract; synthetic numbers are not performance evidence. */
public class PerformanceSnapshotTest {
    @Test public void emptyGroupsAreUnknownNotZero()throws Exception{
        PerformanceWindow.Snapshot s=new PerformanceWindow().snapshot();
        assertEquals(0,s.samples);assertEquals(6,s.paths.size());
        for(int i=0;i<6;i++){
            PerformanceWindow.Path p=s.paths.get(i);assertEquals(i+1,p.tier);assertEquals(0,p.samples);
            assertNull(p.cpuP50Ms);assertNull(p.cpuP95Ms);assertNull(p.wallP50Ms);assertNull(p.wallP95Ms);
            assertTrue(p.json().isNull("cpuP50Ms"));assertTrue(p.json().isNull("wallP95Ms"));
        }
        assertEquals(0,s.nodesObserved);assertEquals(0,s.queries);assertEquals(0,s.memoHits);
    }
    @Test public void nearestRankUsesIndependentClocksAndIncludesZero(){
        PerformanceWindow w=new PerformanceWindow();
        w.record(0,9000000,2,1,2,7,3);w.record(3000000,1000000,2,1,2,7,3);
        w.record(1000000,2000000,2,1,2,7,3);
        PerformanceWindow.Path p=w.snapshot().paths.get(1);
        assertEquals(3,p.samples);assertEquals(1,p.cpuP50Ms,0);assertEquals(3,p.cpuP95Ms,0);
        assertEquals(2,p.wallP50Ms,0);assertEquals(9,p.wallP95Ms,0);
        // No CPU<=wall coercion: clocks have distinct measurement scopes.
        PerformanceWindow single=new PerformanceWindow();single.record(7,0,1,0,0,0,0);
        assertEquals(.000007,single.snapshot().paths.get(0).cpuP50Ms,0);
        assertEquals(0,single.snapshot().paths.get(0).wallP95Ms,0);
    }
    @Test public void evictionAffectsTimingsNotLifetimeCounters(){
        PerformanceWindow w=new PerformanceWindow();
        for(int i=0;i<257;i++)w.record(i*1000000L,(256-i)*1000000L,i==0?6:1,2,3,i,i/2,true);
        PerformanceWindow.Snapshot s=w.snapshot();
        assertEquals(256,s.samples);assertEquals(256,s.paths.get(0).samples);assertEquals(0,s.paths.get(5).samples);
        assertNull(s.paths.get(5).cpuP50Ms);assertEquals(128,s.paths.get(0).cpuP50Ms,0);
        assertEquals(244,s.paths.get(0).cpuP95Ms,0);assertEquals(127,s.paths.get(0).wallP50Ms,0);
        assertEquals(243,s.paths.get(0).wallP95Ms,0);assertEquals(514,s.nodesObserved);
        assertEquals(771,s.queries);assertEquals(257,s.memoHits);assertEquals(256,s.eventCountAtLastPass);assertEquals(128,s.rejectedAtLastPass);
    }
    @Test public void invalidRecordsCannotPartiallyChangeAnyCounter()throws Exception{
        PerformanceWindow w=new PerformanceWindow();w.record(10,20,1,2,3,4,5,true);String before=w.json().toString();
        long[][] invalid={{-1,1,1,0,0,0,0},{1,-1,1,0,0,0,0},{1,1,0,0,0,0,0},{1,1,7,0,0,0,0},
                {1,1,1,-1,0,0,0},{1,1,1,0,-1,0,0},{1,1,1,0,0,-1,0},{1,1,1,0,0,0,-1}};
        for(long[] a:invalid){w.record(a[0],a[1],(int)a[2],(int)a[3],(int)a[4],a[5],a[6],true);assertEquals(before,w.json().toString());}
    }
    @Test public void clearResetsEveryFieldButNotAnEarlierSnapshot()throws Exception{
        PerformanceWindow w=new PerformanceWindow();w.record(Long.MAX_VALUE,Long.MAX_VALUE,6,42,7,99,33,true);
        PerformanceWindow.Snapshot before=w.snapshot();String raw=before.json().toString();w.clear();
        assertEquals(new PerformanceWindow().json().toString(),w.json().toString());assertEquals(raw,before.json().toString());
        w.record(1,2,2,1,1,1,1);assertEquals(1,w.snapshot().samples);assertEquals(raw,before.json().toString());
        assertTrue(Double.isFinite(before.paths.get(5).wallP95Ms));
    }
    @Test public void summariesAreImmutableAndJsonIsDetached()throws Exception{
        PerformanceWindow w=new PerformanceWindow();w.record(1,2,3,0,0,0,0);
        PerformanceWindow.Snapshot s=w.snapshot();
        try{s.paths.clear();fail();}catch(UnsupportedOperationException expected){}
        try{s.paths.set(0,s.paths.get(1));fail();}catch(UnsupportedOperationException expected){}
        JSONObject copy=s.json();copy.put("samples",999);copy.getJSONArray("paths").getJSONObject(2).put("samples",999);
        assertEquals(1,s.samples);assertEquals(1,s.paths.get(2).samples);assertEquals(1,s.json().getInt("samples"));
        assertEquals(1,w.json().getJSONArray("paths").getJSONObject(2).getInt("samples"));
    }
    @Test public void machineSchemaAndExistingMetadataRemainExact()throws Exception{
        PerformanceWindow w=new PerformanceWindow();w.record(1250000,200500000,2,11,5,100,20,true);
        JSONObject j=w.json();
        assertEquals(new HashSet<>(Arrays.asList("capacity","samples","eventCountAtLastPass","rejectedAtLastPass","nodesObserved","queries","memoHits", "timingScope","counterScope","paths","visualStatus","batteryStatus")),keys(j));
        assertEquals(256,j.getInt("capacity"));assertEquals("whole-pass-grouped-by-last-tier",j.getString("timingScope"));
        assertEquals("main-cascade-excludes-reference-trees-scene-helpers-and-revalidation",j.getString("counterScope"));
        assertEquals("not-connected",j.getString("visualStatus"));assertEquals("not-measured",j.getString("batteryStatus"));
        for(int i=0;i<6;i++){
            JSONObject p=j.getJSONArray("paths").getJSONObject(i);
            assertEquals(new HashSet<>(Arrays.asList("tier","samples","cpuP50Ms","cpuP95Ms","wallP50Ms","wallP95Ms")),keys(p));
            assertEquals(i+1,p.getInt("tier"));
            if(i==1){assertEquals(1.25,p.getDouble("cpuP50Ms"),0);assertEquals(200.5,p.getDouble("wallP95Ms"),0);}
            else{assertTrue(p.isNull("cpuP50Ms"));assertTrue(p.isNull("wallP95Ms"));}
        }
    }
    @Test public void highWaterEventsDoNotDecreaseWhenProducerCountersRestart(){
        PerformanceWindow w=new PerformanceWindow();w.record(0,0,1,1,1,100,50);w.record(0,0,2,1,1,1,0);
        assertEquals(100,w.snapshot().eventCountAtLastPass);assertEquals(50,w.snapshot().rejectedAtLastPass);
        w.clear();w.record(0,0,2,1,1,1,0);assertEquals(1,w.snapshot().eventCountAtLastPass);assertEquals(0,w.snapshot().rejectedAtLastPass);
    }
    @Test public void seededRollingOracleSeparatesEveryTierAndCounter(){
        Random random=new Random(0x256CAFEL);PerformanceWindow w=new PerformanceWindow();List<long[]> ring=new ArrayList<>();
        long nodes=0,queries=0,hits=0,events=0,rejected=0;
        for(int i=0;i<1200;i++){
            if(i%193==192){w.clear();ring.clear();nodes=queries=hits=events=rejected=0;}
            long cpu=random.nextInt(10000000),wall=random.nextInt(100000000),e=random.nextInt(1000),r=random.nextInt(100);
            int tier=1+random.nextInt(6),n=random.nextInt(301),q=random.nextInt(11);boolean hit=random.nextBoolean();
            w.record(cpu,wall,tier,n,q,e,r,hit);ring.add(new long[]{cpu,wall,tier});if(ring.size()>256)ring.remove(0);
            nodes+=n;queries+=q;if(hit)hits++;events=Math.max(events,e);rejected=Math.max(rejected,r);
            PerformanceWindow.Snapshot s=w.snapshot();assertEquals(ring.size(),s.samples);assertEquals(nodes,s.nodesObserved);assertEquals(queries,s.queries);
            assertEquals(hits,s.memoHits);assertEquals(events,s.eventCountAtLastPass);assertEquals(rejected,s.rejectedAtLastPass);
            for(PerformanceWindow.Path p:s.paths){
                List<Long> c=new ArrayList<>(),t=new ArrayList<>();for(long[] sample:ring)if(sample[2]==p.tier){c.add(sample[0]);t.add(sample[1]);}
                Collections.sort(c);Collections.sort(t);assertEquals(c.size(),p.samples);
                assertEquals(oracle(c,.5),p.cpuP50Ms);assertEquals(oracle(c,.95),p.cpuP95Ms);
                assertEquals(oracle(t,.5),p.wallP50Ms);assertEquals(oracle(t,.95),p.wallP95Ms);
            }
        }
    }
    private static Set<String> keys(JSONObject object){
        Set<String> keys=new HashSet<>();for(Iterator<String> it=object.keys();it.hasNext();)keys.add(it.next());return keys;
    }
    private static Double oracle(List<Long> sorted,double fraction){return sorted.isEmpty()?null:sorted.get((int)Math.ceil(sorted.size()*fraction)-1)/1000000.0;}
    @Test public void concurrentReadsAreCoherentDetachedSnapshots()throws Exception{
        PerformanceWindow w=new PerformanceWindow();CountDownLatch start=new CountDownLatch(1);AtomicReference<Throwable> failure=new AtomicReference<>();
        Thread writer=new Thread(()->{try{start.await();for(int i=0;i<1500;i++){if(i%71==0)w.clear();w.record(1,2,1,1,2,0,0,true);}}catch(Throwable e){failure.set(e);}});
        writer.start();start.countDown();
        try{for(int i=0;i<1500;i++){
            PerformanceWindow.Snapshot s=w.snapshot();int sum=0;for(PerformanceWindow.Path p:s.paths)sum+=p.samples;
            assertEquals(s.samples,sum);assertEquals(s.nodesObserved,s.memoHits);assertEquals(2*s.nodesObserved,s.queries);
            assertEquals(s.samples,s.nodesObserved);String before=s.json().toString();assertEquals(before,s.json().toString());
        }}finally{writer.join(10000);}
        assertFalse("Writer stuck",writer.isAlive());if(failure.get()!=null)throw new AssertionError(failure.get());
    }
}
