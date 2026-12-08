package io.github.adkiller.core;

import org.junit.Test;
import static org.junit.Assert.*;

public final class IdleModelGateTest {
    @Test public void leaseRejectsConcurrentWorkAndExactSixtySecondExpiryIsInclusive(){
        IdleModelGate gate=new IdleModelGate();long token=gate.begin();assertTrue(token>0);assertEquals(0,gate.begin());
        assertFalse(gate.expire(token,999999));assertEquals(token,gate.finish(1000));
        assertFalse(gate.expire(token,60999));assertTrue(gate.expire(token,61000));assertEquals(0,gate.begin());
        gate.closed();assertTrue(gate.begin()>token);
    }
    @Test public void staleTimerCannotCloseReusedModelEvenAfterNewWorkFinishes(){
        IdleModelGate gate=new IdleModelGate();long old=gate.begin();gate.finish(0);long fresh=gate.begin();
        assertFalse(gate.expire(old,90000));gate.finish(50000);
        assertFalse(gate.expire(old,110000));assertFalse(gate.expire(fresh,109999));assertTrue(gate.expire(fresh,110000));
    }
    @Test public void badClockFailsClosedOnlyWhenNotLeased(){
        IdleModelGate gate=new IdleModelGate();long token=gate.begin();assertFalse(gate.expire(token,-1));gate.finish(100);
        assertTrue(gate.expire(token,99));assertFalse(gate.expire(token,100000));
    }
    @Test public void noLeaseOrDoubleFinishIsNotAValidIdleOrigin(){
        IdleModelGate gate=new IdleModelGate();assertFalse(gate.expire(0,100000));
        try{gate.finish(0);fail();}catch(IllegalStateException expected){}
        gate.begin();gate.finish(0);
        try{gate.finish(1);fail();}catch(IllegalStateException expected){}
    }
    @Test public void negativeFinishDoesNotReleaseTheActiveLease(){
        IdleModelGate gate=new IdleModelGate();long token=gate.begin();
        try{gate.finish(-1);fail();}catch(IllegalStateException expected){}
        assertEquals(0,gate.begin());assertFalse(gate.expire(token,100000));gate.finish(0);assertTrue(gate.expire(token,60000));
    }
}
