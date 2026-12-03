package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.Collections;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;

public final class ReferenceImportTest {
    private final String input="{apps:[{id:'com.example.test',groups:[{key:1,rules:[\"@Button[text='跳过广告'] < FrameLayout[childCount=2]\"]}]}]}";
    @Test public void referenceImportIsExplicitDisabledAndRoundTrips() throws Exception {
        assertEquals(0,RuleImport.parse(input,Collections.emptyList()).rules.size());
        RuleImport.Report r=RuleImport.parseForApps(input,Collections.emptyList(),null,SnapshotSelectors::validate);
        assertEquals(1,r.rules.size());Rule rule=r.rules.get(0);assertFalse(rule.enabled);assertTrue(rule.gkd.reference);
        assertFalse(rule.gkd.matches(new NodeSelector.Node(),rule.packageName,null,1,1));
        assertTrue(rule.gkd.contextMatches(rule.packageName,null,1,1));
        Config config=new Config();config.master=true;config.rules.add(rule);config.enabledApps.add(rule.packageName);
        Config restored=Config.fromImport(config.toJson().toString());assertFalse(restored.master);assertTrue(restored.rules.get(0).gkd.reference);
        assertEquals(rule.gkd.expression(),restored.rules.get(0).gkd.expression());
    }
    @Test public void unsupportedConditionsAndActionsAreNotDropped() throws Exception {
        for(String rule:new String[]{
            "{matches:\"[text='跳过广告']\",action:'clickCenter'}",
            "{matches:\"[unknown=null]\"}",
            "{matches:[\"[text='跳过广告']\",\"[text='hello']\"]}",
            "{matches:\"[text='跳过广告']\",preKeys:[1]}",
            "{matches:\"[text='跳过广告']\",anyMatches:[\"[text='hello']\"]}"}){
            String source="{apps:[{id:'com.example.test',groups:[{key:1,rules:["+rule+"]}]}]}";
            assertTrue(RuleImport.parseForApps(source,Collections.emptyList(),null,SnapshotSelectors::validate).rules.isEmpty());
        }
        JSONObject data=new JSONObject().put("engine","unknown").put("selector","[text='跳过广告']").put("contexts",new JSONArray()).put("windowMs",10000);
        try{new GkdSpec(data);fail();}catch(IllegalArgumentException expected){}
    }
}
