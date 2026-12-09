package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import java.util.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BulkAppSelectionTest {
    @Test public void currentVisibleAppsAreSelectedWithoutWhitelistOrSystemProtectionBypass(){
        Config c=new Config();c.whitelist.add("com.example.safe");
        List<String> visible=Arrays.asList("com.example.one","com.example.one","com.example.safe","io.github.adkiller",
                "com.android.systemui","com.android.settings","com.android.permissioncontroller","com.google.android.permissioncontroller",
                "com.android.packageinstaller","com.google.android.packageinstaller");
        assertEquals(Collections.singleton("com.example.one"),BulkAppSelection.additions(visible,"io.github.adkiller",c));
        BulkAppSelection.apply(visible,"io.github.adkiller",c);
        assertEquals(Collections.singleton("com.example.one"),c.enabledApps);
        assertEquals(Collections.singleton("com.example.safe"),c.whitelist);assertTrue(c.bulkScopeConfirmed);assertFalse(c.master);
    }
    @Test public void confirmEnablesBuiltinButDoesNotEnableImportedRulesOrGrantOtherModes()throws Exception{
        Config c=new Config();c.master=true;c.builtin=false;c.enabledApps.add("com.example.old");c.privileged=false;
        c.rules.add(new Rule("disabled","com.example.one","跳过广告","",false));
        BulkAppSelection.apply(Collections.singleton("com.example.one"),"io.github.adkiller",c);
        assertEquals(new HashSet<>(Arrays.asList("com.example.old","com.example.one")),c.enabledApps);
        assertTrue(c.builtin);assertFalse(c.master);assertFalse(c.rules.get(0).enabled);assertFalse(c.privileged);
        assertFalse(c.biliPause);assertFalse(c.manualExit);assertTrue(c.advancedApps.isEmpty());assertTrue(c.videoApps.isEmpty());
    }
    @Test public void planDoesNotMutateAndReturnedAdditionsAreImmutable()throws Exception{
        Config c=new Config();List<String> visible=new ArrayList<>(Arrays.asList("com.example.two","com.example.one"));
        String before=c.toJson().toString();Set<String> plan=BulkAppSelection.additions(visible,"io.github.adkiller",c);
        assertEquals(before,c.toJson().toString());assertEquals("com.example.two",visible.get(0));
        assertEquals(Arrays.asList("com.example.one","com.example.two"),new ArrayList<>(plan));
        try{plan.add("com.example.extra");fail();}catch(UnsupportedOperationException expected){}
    }
    @Test public void latestWhitelistIsRevalidatedAndAlreadySelectedAppsAreNotCountedAsNew(){
        Config c=new Config();c.enabledApps.add("com.example.old");
        List<String> visible=Arrays.asList("com.example.old","com.example.newapp");
        assertEquals(Collections.singleton("com.example.newapp"),BulkAppSelection.additions(visible,"io.github.adkiller",c));
        c.whitelist.add("com.example.newapp");BulkAppSelection.apply(visible,"io.github.adkiller",c);
        assertFalse(c.enabledApps.contains("com.example.newapp"));
    }
    @Test public void invalidOrOverCapacitySnapshotCannotPartiallyChangeConfig()throws Exception{
        List<List<String>> bad=new ArrayList<>();bad.add(Arrays.asList("com.example.good","*"));
        List<String> many=new ArrayList<>();for(int i=0;i<1001;i++)many.add("com.example.app"+i);bad.add(many);
        for(List<String> input:bad){
            Config c=new Config();c.builtin=false;c.master=true;String before=c.toJson().toString();
            try{BulkAppSelection.apply(input,"io.github.adkiller",c);fail();}catch(IllegalArgumentException expected){}
            assertEquals(before,c.toJson().toString());
        }
        Config c=new Config();for(int i=0;i<1000;i++)c.enabledApps.add("com.example.app"+i);
        String before=c.toJson().toString();
        try{BulkAppSelection.apply(Collections.singleton("com.example.extra"),"io.github.adkiller",c);fail();}catch(IllegalArgumentException expected){}
        assertEquals(before,c.toJson().toString());
    }
    @Test public void snapshotPreferenceRoundTripsButDoesNotAddFutureAppsAndImportResetsConfirmation()throws Exception{
        Config c=new Config();BulkAppSelection.apply(Collections.singleton("com.example.one"),"io.github.adkiller",c);
        Config local=Config.fromJson(c.toJson().toString());assertTrue(local.bulkScopeConfirmed);
        assertFalse(local.enabledApps.contains("com.example.newapp"));
        Config imported=Config.fromImport(c.toJson().toString());assertFalse(imported.bulkScopeConfirmed);assertFalse(imported.master);
        assertEquals(c.enabledApps,imported.enabledApps);
    }
    @Test public void oldConfigurationsNeverAcquireBulkConfirmationAndInvalidTypesRefuse()throws Exception{
        JSONObject json=new Config().toJson();json.remove("bulkScopeConfirmed");assertFalse(Config.fromJson(json.toString()).bulkScopeConfirmed);
        json.put("bulkScopeConfirmed","true");
        try{Config.fromJson(json.toString());fail();}catch(IllegalArgumentException expected){}
    }
}
