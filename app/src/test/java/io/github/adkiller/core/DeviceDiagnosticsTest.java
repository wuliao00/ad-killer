package io.github.adkiller.core;

import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.adkiller.core.DeviceDiagnostics.Flag.*;
import static io.github.adkiller.core.DeviceDiagnostics.ShizukuState.AUTHORIZED;
import static io.github.adkiller.core.DeviceDiagnostics.ShizukuState.STOPPED;
import static io.github.adkiller.core.DeviceDiagnostics.NextStep.*;

public final class DeviceDiagnosticsTest {
    private DeviceDiagnostics snapshot(boolean master,boolean privileged,DeviceDiagnostics.Flag consent,
                                       DeviceDiagnostics.Flag access,DeviceDiagnostics.ShizukuState shizuku,
                                       DeviceDiagnostics.Flag lock,DeviceDiagnostics.Flag started,DeviceDiagnostics.Flag running){
        return new DeviceDiagnostics(35,new DeviceDiagnostics.App(master,privileged,consent,7,3,11,2,1),
                access,shizuku,NO,NO,lock,started,running);
    }
    @Test public void pausedSwitchIsNotMistakenForReadinessEvenWithAuthorizedHost(){
        assertEquals(PAUSED,snapshot(false,true,YES,YES,AUTHORIZED,NO,YES,YES).nextStep());
    }
    @Test public void missingOrUnknownConsentCannotLeadToFixtureSuggestion(){
        for(DeviceDiagnostics.Flag consent:new DeviceDiagnostics.Flag[]{NO,UNKNOWN,null})
            assertEquals(CONSENT,snapshot(true,false,consent,YES,AUTHORIZED,NO,YES,YES).nextStep());
    }
    @Test public void lockAndUnreadableLockAreNotUnlocked(){
        for(boolean privileged:new boolean[]{false,true}){
            assertEquals(UNLOCK,snapshot(true,privileged,YES,YES,AUTHORIZED,YES,YES,YES).nextStep());
            assertEquals(CHECK_LOCK,snapshot(true,privileged,YES,YES,AUTHORIZED,null,YES,YES).nextStep());
        }
    }
    @Test public void ordinaryModeDoesNotRequireShizukuAndDoesNotTreatUnknownAccessAsEnabled(){
        for(DeviceDiagnostics.ShizukuState state:DeviceDiagnostics.ShizukuState.values()){
            assertEquals(VERIFY_FIXTURE,snapshot(true,false,YES,YES,state,NO,NO,NO).nextStep());
            assertEquals(ACCESSIBILITY,snapshot(true,false,YES,NO,state,NO,YES,YES).nextStep());
            assertEquals(ACCESSIBILITY,snapshot(true,false,YES,UNKNOWN,state,NO,YES,YES).nextStep());
        }
    }
    @Test public void privilegedModeNeedsGrantAndBothHostObservationsForManualFixtureSuggestion(){
        for(DeviceDiagnostics.ShizukuState state:DeviceDiagnostics.ShizukuState.values()){
            DeviceDiagnostics.NextStep expected=state==AUTHORIZED?VERIFY_FIXTURE:SHIZUKU;
            assertEquals(expected,snapshot(true,true,YES,NO,state,NO,YES,YES).nextStep());
        }
        for(DeviceDiagnostics.Flag started:DeviceDiagnostics.Flag.values())
            for(DeviceDiagnostics.Flag running:DeviceDiagnostics.Flag.values())
                assertEquals(started==YES && running==YES?VERIFY_FIXTURE:HOST,
                        snapshot(true,true,YES,YES,AUTHORIZED,NO,started,running).nextStep());
    }
    @Test public void unavailableFieldsStayUnknownAndCountsAreDetachedValues(){
        DeviceDiagnostics.App app=new DeviceDiagnostics.App(true,false,null,1,2,3,4,5);
        DeviceDiagnostics observation=new DeviceDiagnostics(26,app,null,null,null,null,null,null,null);
        assertEquals(UNKNOWN,app.consented);assertEquals(UNKNOWN,observation.accessibility);
        assertEquals(UNKNOWN,observation.notifications);assertEquals(UNKNOWN,observation.batteryExempt);
        assertEquals(UNKNOWN,observation.locked);assertEquals(UNKNOWN,observation.hostStarted);
        assertEquals(UNKNOWN,observation.hostRunning);assertEquals(DeviceDiagnostics.ShizukuState.UNKNOWN,observation.shizuku);
        assertEquals(1,app.selected);assertEquals(2,app.whitelisted);assertEquals(3,app.rules);
        assertEquals(4,app.video);assertEquals(5,app.advanced);
    }
    @Test public void invalidObservationsRefuseRatherThanInventZeroCounts(){
        for(int i=0;i<5;i++){
            int[] counts={0,0,0,0,0};counts[i]=-1;
            try{new DeviceDiagnostics.App(false,false,NO,counts[0],counts[1],counts[2],counts[3],counts[4]);fail();}
            catch(IllegalArgumentException expected){}
        }
        try{new DeviceDiagnostics(25,new DeviceDiagnostics.App(false,false,NO,0,0,0,0,0),NO,STOPPED,NO,NO,NO,NO,NO);fail();}
        catch(IllegalArgumentException expected){}
        try{new DeviceDiagnostics(35,null,NO,STOPPED,NO,NO,NO,NO,NO);fail();}
        catch(IllegalArgumentException expected){}
    }
    @Test public void notificationDenialAndBatteryExemptionDoNotBecomeAuthorization(){
        DeviceDiagnostics.App app=new DeviceDiagnostics.App(true,false,YES,1,0,1,0,0);
        for(DeviceDiagnostics.Flag notification:DeviceDiagnostics.Flag.values())
            for(DeviceDiagnostics.Flag exemption:DeviceDiagnostics.Flag.values()){
                DeviceDiagnostics d=new DeviceDiagnostics(35,app,NO,AUTHORIZED,notification,exemption,NO,YES,YES);
                assertEquals(ACCESSIBILITY,d.nextStep());
            }
    }
}
