package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;

public final class CompoundImportTest {
    private String source(JSONObject rule)throws Exception {
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(new JSONObject().put("key",1).put("rules",new JSONArray().put(rule)))))).toString();
    }
    private RuleImport.Report parse(JSONObject rule)throws Exception {
        return RuleImport.parseForApps(source(rule),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    @Test public void combinationsAreExplicitDisabledAndRetainAllSelectors()throws Exception {
        JSONObject rule=new JSONObject().put("matches",new JSONArray().put("[text='marker']").put("[text='跳过广告']"))
                .put("anyMatches",new JSONArray().put("[text='optional']").put("[text='marker']"))
                .put("excludeMatches","[text='blocked']").put("excludeAllMatches",new JSONArray().put("[text='other-blocker']"));
        assertEquals(0,RuleImport.parse(source(rule),Collections.emptyList()).rules.size());
        RuleImport.Report report=parse(rule);assertEquals(1,report.rules.size());Rule r=report.rules.get(0);
        assertTrue(r.gkd.compound);assertTrue(r.gkd.reference);assertFalse(r.enabled);
        assertEquals(2,r.gkd.positiveMatches.size());assertEquals(2,r.gkd.anyMatches.size());
        assertEquals("[text='blocked']",r.gkd.excludeMatches.get(0));assertEquals(1,r.gkd.excludeAllMatches.size());
        Config c=new Config();c.master=true;c.rules.add(r);Config restored=Config.fromImport(c.toJson().toString());
        assertFalse(restored.master);assertTrue(restored.rules.get(0).gkd.compound);
        assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
        assertFalse(r.gkd.matches(new NodeSelector.Node(),r.packageName,null,1,1));
        try{r.gkd.excludeMatches.add("*");fail();}catch(UnsupportedOperationException expected){}
    }
    @Test public void noNegativeOnlyRulesNoUnknownOrMixedSchemas()throws Exception {
        for(JSONObject rule:Arrays.asList(new JSONObject().put("excludeMatches","[text='block']"),
                new JSONObject().put("matches",new JSONArray()),
                new JSONObject().put("anyMatches",new JSONArray().put(1)),
                new JSONObject().put("matches","[text='跳过广告']").put("excludeMatches","[unknown=null]"),
                new JSONObject().put("matches","[text='跳过广告']").put("preKeys",new JSONArray().put(1))))assertTrue(parse(rule).rules.isEmpty());
        GkdSpec spec=parse(new JSONObject().put("anyMatches","[text='跳过广告']")).rules.get(0).gkd;
        for(JSONObject invalid:Arrays.asList(spec.json().put("selector","*"),spec.json().put("engine","gkd-reference-v1"),
                spec.json().put("anyMatches",JSONObject.NULL),spec.json().put("unknown",true))){
            try{new GkdSpec(invalid);fail();}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void expressionBudgetsApplyBeforeCompilation()throws Exception {
        JSONArray many=new JSONArray();for(int n=0;n<17;n++)many.put("[text='跳过广告']");
        final int[] calls={0};
        assertTrue(RuleImport.parseForApps(source(new JSONObject().put("matches",many)),Collections.emptyList(),null,s->calls[0]++).rules.isEmpty());
        assertEquals(0,calls[0]);
        JSONArray chars=new JSONArray();for(int n=0;n<5;n++)chars.put("[text='"+String.join("",Collections.nCopies(3500,"x"))+"']");
        assertTrue(parse(new JSONObject().put("matches",chars)).rules.isEmpty());
        assertTrue(parse(new JSONObject().put("matches",new JSONArray().put("*".repeat(4097)))).rules.isEmpty());
    }
}
