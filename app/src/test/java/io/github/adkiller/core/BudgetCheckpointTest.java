package io.github.adkiller.core;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import org.junit.Test;
import static org.junit.Assert.*;

/** Fake clocks prove observation does not read a clock, charge work, renew time, or authorize success. */
public final class BudgetCheckpointTest {
    private RuntimeException reject(RoiTemplate.Budget budget,int operations,RoiTemplate.Failure expected){
        try{budget.tick(operations);fail("Expected "+expected);return null;}
        catch(RuntimeException refusal){assertEquals(expected,RoiTemplate.failureOf(refusal));return refusal;}
    }
    private RoiTemplate.Pixels image(){
        return new RoiTemplate.Pixels(){
            public int width(){return 4;}public int height(){return 2;}
            public int argb(int x,int y){return x<2?0xff000000:0xffffffff;}
        };
    }
    @Test public void startAndAcceptedSnapshotsReadNoClockAndStayImmutable(){
        AtomicInteger reads=new AtomicInteger();long[] now={1000};
        RoiTemplate.Budget budget=new RoiTemplate.Budget(20,100,()->{reads.incrementAndGet();return now[0];});
        RoiTemplate.Checkpoint start=budget.checkpoint();assertEquals(1,reads.get());
        assertEquals(RoiTemplate.Checkpoint.Basis.START,start.basis);assertEquals(0,start.observedElapsedNanos);
        assertEquals(-1,start.gapSinceAcceptedNanos);assertEquals(0,start.chargedOperations);
        now[0]=1010;budget.tick(3);RoiTemplate.Checkpoint accepted=budget.checkpoint();
        assertEquals(2,reads.get());assertEquals(RoiTemplate.Checkpoint.Basis.LAST_ACCEPTED,accepted.basis);
        assertEquals(10,accepted.observedElapsedNanos);assertEquals(3,accepted.chargedOperations);
        assertEquals(-1,accepted.gapSinceAcceptedNanos);assertEquals(0,accepted.requestedOperations);
        now[0]=1020;budget.tick(2);assertEquals(3,reads.get());
        assertEquals(3,accepted.chargedOperations);assertEquals(10,accepted.observedElapsedNanos);
        assertEquals(0,start.chargedOperations);assertEquals(5,budget.checkpoint().chargedOperations);
    }
    @Test public void exactDeadlineShowsRefusedReadAndGapWithoutChargingIt(){
        long[] now={1000};RoiTemplate.Budget budget=new RoiTemplate.Budget(20,100,()->now[0]);
        now[0]=1010;budget.tick(3);now[0]=1100;
        RuntimeException refusal=reject(budget,4,RoiTemplate.Failure.TIME);
        RoiTemplate.Checkpoint sample=RoiTemplate.checkpointOf(refusal,budget);
        assertEquals(RoiTemplate.Checkpoint.Basis.REFUSED_CHECK,sample.basis);
        assertEquals(100,sample.observedElapsedNanos);assertEquals(90,sample.gapSinceAcceptedNanos);
        assertEquals(3,sample.chargedOperations);assertEquals(4,sample.requestedOperations);
        assertEquals("checkpoint=REFUSED_CHECK observedElapsedNs=100 gapSinceAcceptedNs=90 chargedOps=3 requestedOps=4",sample.diagnostic());
        assertEquals(10,budget.checkpoint().observedElapsedNanos); // No previous-state mutation on refusal.
        now[0]=5000;assertSame(sample,RoiTemplate.checkpointOf(refusal,budget));
        assertEquals(100,sample.observedElapsedNanos);
    }
    @Test public void accumulatedWorkAndOneLongGapRemainDifferentRawObservations(){
        long[] now={0};RoiTemplate.Budget cumulative=new RoiTemplate.Budget(100,100,()->now[0]);
        for(int i=1;i<10;i++){now[0]=10*i;cumulative.tick(1);}now[0]=100;
        RoiTemplate.Checkpoint a=RoiTemplate.checkpointOf(reject(cumulative,1,RoiTemplate.Failure.TIME),cumulative);
        now[0]=0;RoiTemplate.Budget gap=new RoiTemplate.Budget(100,100,()->now[0]);now[0]=100;
        RoiTemplate.Checkpoint b=RoiTemplate.checkpointOf(reject(gap,1,RoiTemplate.Failure.TIME),gap);
        assertEquals(100,a.observedElapsedNanos);assertEquals(a.observedElapsedNanos,b.observedElapsedNanos);
        assertEquals(10,a.gapSinceAcceptedNanos);assertEquals(100,b.gapSinceAcceptedNanos);
        assertEquals(9,a.chargedOperations);assertEquals(0,b.chargedOperations);
    }
    @Test public void operationRefusalDoesNotChargeOrAdvanceAcceptedState(){
        long[] now={100};RoiTemplate.Budget budget=new RoiTemplate.Budget(3,100,()->now[0]);
        now[0]=110;budget.tick(2);now[0]=120;
        RoiTemplate.Checkpoint failed=RoiTemplate.checkpointOf(reject(budget,2,RoiTemplate.Failure.OPERATIONS),budget);
        assertEquals(20,failed.observedElapsedNanos);assertEquals(10,failed.gapSinceAcceptedNanos);
        assertEquals(2,failed.chargedOperations);assertEquals(2,failed.requestedOperations);
        assertEquals(10,budget.checkpoint().observedElapsedNanos);
        // Existing Budget behavior remains: rejection does not latch or renew an allowance.
        now[0]=115;budget.tick(1);assertEquals(3,budget.checkpoint().chargedOperations);
        assertEquals(15,budget.checkpoint().observedElapsedNanos);assertEquals(2,failed.chargedOperations);
        reject(budget,1,RoiTemplate.Failure.OPERATIONS);
    }
    @Test public void interruptionClockTimeAndOperationPrecedenceIsUnchanged(){
        long[] now={100};RoiTemplate.Budget budget=new RoiTemplate.Budget(1,10,()->now[0]);
        now[0]=99;Thread.currentThread().interrupt();
        try{RoiTemplate.Checkpoint c=RoiTemplate.checkpointOf(reject(budget,0,RoiTemplate.Failure.INTERRUPTED),budget);
            assertEquals(-1,c.observedElapsedNanos);assertEquals(-1,c.gapSinceAcceptedNanos);
        }finally{Thread.interrupted();}
        reject(budget,0,RoiTemplate.Failure.CLOCK);now[0]=110;reject(budget,0,RoiTemplate.Failure.TIME);
        now[0]=101;reject(budget,0,RoiTemplate.Failure.OPERATIONS);budget.tick(1);
        assertEquals(1,budget.checkpoint().chargedOperations);
    }
    @Test public void negativeOriginIsValidButBackwardOrOverflowClocksAreUnknown(){
        long[] now={-100};RoiTemplate.Budget budget=new RoiTemplate.Budget(5,100,()->now[0]);
        now[0]=-90;budget.tick(1);now[0]=-80;
        RoiTemplate.Checkpoint valid=RoiTemplate.checkpointOf(reject(budget,10,RoiTemplate.Failure.OPERATIONS),budget);
        assertEquals(20,valid.observedElapsedNanos);assertEquals(10,valid.gapSinceAcceptedNanos);
        now[0]=-95;RoiTemplate.Checkpoint reversed=RoiTemplate.checkpointOf(reject(budget,1,RoiTemplate.Failure.CLOCK),budget);
        assertEquals(-1,reversed.observedElapsedNanos);assertEquals(-1,reversed.gapSinceAcceptedNanos);
        now[0]=Long.MIN_VALUE;RoiTemplate.Budget overflow=new RoiTemplate.Budget(5,100,()->now[0]);now[0]=Long.MAX_VALUE;
        RoiTemplate.Checkpoint invalid=RoiTemplate.checkpointOf(reject(overflow,1,RoiTemplate.Failure.CLOCK),overflow);
        assertEquals(-1,invalid.observedElapsedNanos);assertEquals(-1,invalid.gapSinceAcceptedNanos);
    }
    @Test public void pixelReadFailureReportsOnlyLastAcceptedClockNotTimeOfFailure(){
        long[] now={1000};RoiTemplate.Budget budget=new RoiTemplate.Budget(100,100,()->now[0]);
        RoiTemplate.Pixels unreadable=new RoiTemplate.Pixels(){
            public int width(){return 4;}public int height(){return 2;}
            public void prepare(RoiTemplate.Roi roi){now[0]=9000;throw new IllegalStateException("Do not echo this");}
            public int argb(int x,int y){throw new AssertionError();}
        };
        RoiComponents.Result report=RoiComponents.analyze(unreadable,new RoiTemplate.Roi(0,0,4,2),budget);
        assertEquals(RoiComponents.Failure.READ,report.failure);assertEquals(RoiComponents.Stage.PREPARE,report.stage);
        assertEquals(RoiTemplate.Checkpoint.Basis.LAST_ACCEPTED,report.checkpoint.basis);
        assertEquals(0,report.checkpoint.observedElapsedNanos);assertEquals(-1,report.checkpoint.gapSinceAcceptedNanos);
        assertEquals(1,report.checkpoint.chargedOperations);assertFalse(report.checkpoint.diagnostic().contains("echo"));
        assertEquals(0,report.foregroundCells+report.darkCount+report.lightCount);
    }
    @Test public void samplingMergesIdenticalRowTicksWithoutChangingCharge(){
        // A uniform 4x2 fixture has no connected components, so every charge is deterministic:
        // validate + prepare, one merged 2*width sampling tick per row, one threshold tick per
        // row, two component row starts and the final check. This proves the merge keeps the
        // original logical charge and row-level observation while reading one clock per row.
        AtomicInteger reads=new AtomicInteger();RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,4,2);
        RoiTemplate.Pixels uniform=new RoiTemplate.Pixels(){
            public int width(){return 4;}public int height(){return 2;}
            public int argb(int x,int y){return 0xff808080;}
        };
        RoiTemplate.Budget budget=new RoiTemplate.Budget(1000000,150000000L,()->{reads.incrementAndGet();return 0L;});
        reads.set(0);
        RoiComponents.Result report=RoiComponents.analyze(uniform,roi,budget);
        assertTrue(report.complete());
        assertEquals(9,reads.get());
        assertEquals(2+2*4*2+4*2+4*2+1,report.checkpoint.chargedOperations);
        assertEquals(RoiTemplate.Checkpoint.Basis.LAST_ACCEPTED,report.checkpoint.basis);
    }
    @Test public void finalCheckStillDiscardsEveryCountAndCarriesExactRefusedClock(){
        AtomicInteger reads=new AtomicInteger();RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,4,2);
        RoiComponents.Result success=RoiComponents.analyze(image(),roi,new RoiTemplate.Budget(1000000,150000000L,()->{reads.incrementAndGet();return 0;}));
        assertTrue(success.complete());int total=reads.get();assertTrue(total>10);
        assertEquals(RoiTemplate.Checkpoint.Basis.LAST_ACCEPTED,success.checkpoint.basis);
        assertEquals(0,success.checkpoint.observedElapsedNanos);assertEquals(-1,success.checkpoint.gapSinceAcceptedNanos);
        reads.set(0);LongSupplier delayedFinal=()->reads.incrementAndGet()==total?150000000L:0;
        RoiComponents.Result timeout=RoiComponents.analyze(image(),roi,new RoiTemplate.Budget(1000000,150000000L,delayedFinal));
        assertEquals(total,reads.get());assertEquals(RoiComponents.Stage.COMPONENTS,timeout.stage);
        assertEquals(RoiComponents.Failure.TIME,timeout.failure);assertFalse(timeout.complete());
        assertEquals(0,timeout.sampledWidth+timeout.sampledHeight+timeout.darkCount+timeout.lightCount+timeout.foregroundCells+timeout.largestCells);
        assertEquals(150000000L,timeout.checkpoint.observedElapsedNanos);assertEquals(150000000L,timeout.checkpoint.gapSinceAcceptedNanos);
        assertEquals(success.checkpoint.chargedOperations-1,timeout.checkpoint.chargedOperations);
        assertEquals(1,timeout.checkpoint.requestedOperations);
    }
    @Test public void validationAndMissingBudgetCannotInventALaterClockObservation(){
        RoiComponents.Result missing=RoiComponents.analyze(image(),new RoiTemplate.Roi(0,0,4,2),null);
        assertEquals(RoiComponents.Failure.READ,missing.failure);assertNull(missing.checkpoint);
        AtomicInteger reads=new AtomicInteger();RoiTemplate.Budget budget=new RoiTemplate.Budget(1000,100,()->reads.incrementAndGet());
        RoiComponents.Result invalid=RoiComponents.analyze(image(),null,budget);
        assertEquals(1,reads.get());assertEquals(RoiTemplate.Checkpoint.Basis.START,invalid.checkpoint.basis);
        assertEquals(0,invalid.checkpoint.chargedOperations);assertEquals(0,invalid.checkpoint.observedElapsedNanos);
    }
    @Test public void onlyAnonymousImmutablePrimitivesAndBasisCanEscape(){
        java.lang.reflect.Field[] fields=RoiTemplate.Checkpoint.class.getDeclaredFields();assertEquals(5,fields.length);
        for(java.lang.reflect.Field field:fields){assertTrue(java.lang.reflect.Modifier.isFinal(field.getModifiers()));
            assertTrue(field.getType()==long.class || field.getType()==int.class || field.getType()==RoiTemplate.Checkpoint.Basis.class);}
        for(java.lang.reflect.Constructor<?> constructor:RoiTemplate.Checkpoint.class.getDeclaredConstructors())
            assertTrue(java.lang.reflect.Modifier.isPrivate(constructor.getModifiers()));
    }
}
