package io.github.adkiller.core;

import org.junit.Test;
import static org.junit.Assert.*;

public final class WorkTimingTest {
    @Test public void durationsContainNoAbsoluteCountersOrImplicitSuccess(){
        WorkTiming timing=WorkTiming.between(1000000,1700000,2000000,2300000);
        assertEquals(700000,timing.wallNanos);assertEquals(300000,timing.cpuNanos);
        assertEquals("wallNs=700000 threadCpuNs=300000",timing.diagnostic());
    }
    @Test public void legitimateNegativeNanoOriginDoesNotLoseRelativeDuration(){
        WorkTiming timing=WorkTiming.between(-1000000,-300000,10,20);
        assertEquals(700000,timing.wallNanos);assertEquals(10,timing.cpuNanos);
    }
    @Test public void unavailableCpuAndReversedCountersAreUnknownNotZero(){
        assertEquals(-1,WorkTiming.between(10,20,-1,-1).cpuNanos);
        assertEquals(-1,WorkTiming.between(10,20,100,99).cpuNanos);
        assertEquals(-1,WorkTiming.between(20,10,100,101).wallNanos);
        assertEquals(1,WorkTiming.between(20,10,100,101).cpuNanos);
    }
    @Test public void wallOverflowOrWrapIsUnknownRatherThanFastSuccess(){
        assertEquals(-1,WorkTiming.between(Long.MIN_VALUE,Long.MAX_VALUE,0,0).wallNanos);
        assertEquals(-1,WorkTiming.between(Long.MAX_VALUE,Long.MIN_VALUE,0,0).wallNanos);
    }
    @Test public void zeroDurationAndLargeCpuRemainRawMeasurementsNotAnOutcome(){
        WorkTiming zero=WorkTiming.between(1,1,3,3);assertEquals(0,zero.wallNanos);assertEquals(0,zero.cpuNanos);
        WorkTiming coarse=WorkTiming.between(1,2,3,8);assertEquals(1,coarse.wallNanos);assertEquals(5,coarse.cpuNanos);
        assertEquals("wallNs=1 threadCpuNs=5",coarse.diagnostic());
    }
}
