package io.github.adkiller.core;

import java.lang.reflect.Modifier;
import org.junit.Test;
import static org.junit.Assert.*;

public final class WorkerRuntimeCountersTest {
    private WorkerRuntimeCounters counters(long value){return new WorkerRuntimeCounters(value,value,value,value,value,value,value);}
    private void all(WorkerRuntimeCounters value,long expected){
        assertEquals(expected,value.runNanos);assertEquals(expected,value.queueWaitNanos);assertEquals(expected,value.slices);
        assertEquals(expected,value.gcCount);assertEquals(expected,value.gcMillis);assertEquals(expected,value.blockingGcCount);assertEquals(expected,value.blockingGcMillis);
    }
    @Test public void actualUnitsAndIndependentFieldsAreNotMixed(){
        WorkerRuntimeCounters delta=WorkerRuntimeCounters.between(new WorkerRuntimeCounters(10,20,30,4,5,6,7),new WorkerRuntimeCounters(60,80,90,8,11,13,17));
        assertEquals(50,delta.runNanos);assertEquals(60,delta.queueWaitNanos);assertEquals(60,delta.slices);
        assertEquals(4,delta.gcCount);assertEquals(6,delta.gcMillis);assertEquals(7,delta.blockingGcCount);assertEquals(10,delta.blockingGcMillis);
    }
    @Test public void unsupportedCountersAndNullSnapshotsRemainUnknown(){
        all(WorkerRuntimeCounters.between(WorkerRuntimeCounters.UNKNOWN,counters(100)),-1);
        all(WorkerRuntimeCounters.between(counters(100),WorkerRuntimeCounters.UNKNOWN),-1);
        assertSame(WorkerRuntimeCounters.UNKNOWN,WorkerRuntimeCounters.between(null,counters(0)));
        assertSame(WorkerRuntimeCounters.UNKNOWN,WorkerRuntimeCounters.between(counters(0),null));
        all(counters(Long.MIN_VALUE),-1);
    }
    @Test public void resetDoesNotMasqueradeAsZeroWork(){all(WorkerRuntimeCounters.between(counters(100),counters(99)),-1);}
    @Test public void oneResetDoesNotEraseOtherValidDeltas(){
        WorkerRuntimeCounters value=WorkerRuntimeCounters.between(counters(100),new WorkerRuntimeCounters(101,99,102,103,104,105,106));
        assertEquals(1,value.runNanos);assertEquals(-1,value.queueWaitNanos);assertEquals(2,value.slices);
        assertEquals(3,value.gcCount);assertEquals(4,value.gcMillis);assertEquals(5,value.blockingGcCount);assertEquals(6,value.blockingGcMillis);
    }
    @Test public void nonnegativeLongBoundsCannotOverflowAndZeroIsAnObservationNotAMissingValue(){
        all(WorkerRuntimeCounters.between(counters(0),counters(Long.MAX_VALUE)),Long.MAX_VALUE);
        all(WorkerRuntimeCounters.between(counters(Long.MAX_VALUE),counters(Long.MAX_VALUE)),0);
        all(WorkerRuntimeCounters.between(counters(0),counters(0)),0);
    }
    @Test public void fixedNumericSchemaHasNoClockThreadIdentityOrMutableReferences(){
        int fields=0;
        for(java.lang.reflect.Field field:WorkerRuntimeCounters.class.getDeclaredFields()){
            if(Modifier.isStatic(field.getModifiers()))continue;
            assertEquals(long.class,field.getType());assertTrue(Modifier.isFinal(field.getModifiers()));fields++;
        }
        assertEquals(7,fields);
    }
    @Test public void diagnosticLabelsBracketAndProcessScopeRatherThanClaimingGcOrSchedulerRootCause(){
        String text=WorkerRuntimeCounters.between(counters(3),counters(10)).diagnostic();
        assertEquals("runtimeBasis=debug-brackets-not-kernel-phase schedRunNs=7 schedQueueWaitNs=7 schedSlices=7 processGcCount=7 processGcMs=7 processBlockingGcCount=7 processBlockingGcMs=7",text);
        assertTrue(WorkerRuntimeCounters.UNKNOWN.diagnostic().contains("schedQueueWaitNs=-1"));
    }
}
