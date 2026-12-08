package io.github.adkiller.learning;

import io.github.adkiller.core.WorkerRuntimeCounters;
import org.junit.Test;
import static org.junit.Assert.*;

/** Runs against release sources, without an Android device or signing input. */
public final class ComponentRuntimeProbeTest {
    @Test public void releaseCaptureAlwaysReturnsTheUnknownSingleton(){
        for(int i=0;i<4;i++)assertSame(WorkerRuntimeCounters.UNKNOWN,ComponentRuntimeProbe.capture());
    }
    @Test public void releaseCaptureDoesNotConsumeInterruption(){
        boolean previouslyInterrupted=Thread.currentThread().isInterrupted();
        try{
            Thread.currentThread().interrupt();
            assertSame(WorkerRuntimeCounters.UNKNOWN,ComponentRuntimeProbe.capture());
            assertTrue(Thread.currentThread().isInterrupted());
        }finally{
            Thread.interrupted();
            if(previouslyInterrupted)Thread.currentThread().interrupt();
        }
    }
    @Test public void releaseCaptureNeverClaimsZeroCostOrNoGc(){
        WorkerRuntimeCounters result=ComponentRuntimeProbe.capture();
        assertEquals(-1,result.runNanos);assertEquals(-1,result.queueWaitNanos);assertEquals(-1,result.slices);
        assertEquals(-1,result.gcCount);assertEquals(-1,result.gcMillis);
        assertEquals(-1,result.blockingGcCount);assertEquals(-1,result.blockingGcMillis);
    }
}
