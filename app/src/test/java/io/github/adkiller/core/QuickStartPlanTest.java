package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.adkiller.core.QuickStartPlan.Step.*;

public final class QuickStartPlanTest {
    @Test public void pauseIsAlwaysFirstEvenWithMissingScopeRulesConsentAndPermission(){
        for(int apps:new int[]{0,1})for(boolean rules:new boolean[]{false,true})
            for(boolean consent:new boolean[]{false,true})for(boolean authorized:new boolean[]{false,true})
                assertEquals(PAUSE,QuickStartPlan.next(true,apps,rules,consent,authorized));
    }
    @Test public void noScopeMustNeverSuggestStartEvenWithAllPermissions(){
        assertEquals(CHOOSE_APPS,QuickStartPlan.next(false,0,true,true,true));
        assertEquals(CHOOSE_APPS,QuickStartPlan.next(false,0,false,false,false));
    }
    @Test public void disabledRulesRemainASeparateExplicitChoice(){
        assertEquals(CHOOSE_RULES,QuickStartPlan.next(false,1,false,true,true));
        assertEquals(CHOOSE_RULES,QuickStartPlan.next(false,1,false,false,false));
    }
    @Test public void disclosureAndPermissionRemainIndependentRequirements(){
        assertEquals(CONSENT,QuickStartPlan.next(false,1,true,false,true));
        assertEquals(CONSENT,QuickStartPlan.next(false,1,true,false,false));
        assertEquals(AUTHORIZE,QuickStartPlan.next(false,1,true,true,false));
        assertEquals(START,QuickStartPlan.next(false,1,true,true,true));
    }
    @Test public void builtinDefaultsDoNotSelectAppsGrantAdvancedOrEnableMaster()throws Exception{
        Config config=new Config();assertTrue(config.builtin);assertFalse(config.master);
        assertTrue(config.enabledApps.isEmpty());assertTrue(config.advancedApps.isEmpty());assertTrue(config.rules.isEmpty());
        String before=config.toJson().toString();
        assertEquals(CHOOSE_APPS,QuickStartPlan.next(config.master,0,config.builtin,false,false));
        assertEquals(before,config.toJson().toString());
        config.builtin=false;
        Config copy=Config.fromJson(config.toJson().toString());assertFalse(copy.builtin);
    }
    @Test public void invalidScopeCountRefusesRatherThanTreatingItAsReady(){
        try{QuickStartPlan.next(false,-1,true,true,true);fail();}catch(IllegalArgumentException expected){}
    }
}
