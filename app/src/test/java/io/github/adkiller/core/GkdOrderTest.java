package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdOrderTest {
    private JSONObject rule()throws Exception{return new JSONObject().put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject rule:rules)values.put(rule);
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(group.put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject input)throws Exception{
        return RuleImport.parseForApps(input.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    private Rule enable(Rule source,String id){return new Rule(id,source.packageName,source.label,source.viewId,true,source.textOnly,source.gkd);}
    private Rule ordered(int order,String id)throws Exception{
        RuleImport.Report result=parse(source(new JSONObject(),rule().put("order",order)));
        assertEquals(result.summary().toString(),1,result.rules.size());return enable(result.rules.get(0),id);
    }
    @Test public void groupRuleOverrideAndDefaultAreExplicitAndKeepRawLayers()throws Exception{
        RuleImport.Report report=parse(source(new JSONObject().put("order",20),rule(),rule().put("order",-2),rule().put("order",0)));
        assertEquals(3,report.rules.size());int[] expected={20,-2,0};
        for(int i=0;i<3;i++){
            GkdSpec spec=report.rules.get(i).gkd;assertTrue(spec.reference);assertTrue(spec.compound);assertFalse(report.rules.get(i).enabled);
            assertEquals("gkd-reference-v6",spec.json().getString("engine"));assertEquals("gkd-reference-v2",spec.json().getJSONObject("base").getString("engine"));
            assertEquals(expected[i],spec.order.value);assertEquals(20,spec.order.json().getJSONObject(0).getInt("order"));
        }
        assertNull(parse(source(new JSONObject(),rule())).rules.get(0).gkd.order);
        assertEquals(0,new GkdOrder(new JSONArray().put(new JSONObject()).put(new JSONObject())).value);
    }
    @Test public void signedExtremesAndStableTiesAreSortedWithoutOverflow()throws Exception{
        Rule positive=ordered(Integer.MAX_VALUE,"max"),a=ordered(-5,"a"),b=ordered(-5,"b"),negative=ordered(Integer.MIN_VALUE,"min");
        Rule implicit=enable(parse(source(new JSONObject(),rule())).rules.get(0),"legacy");
        List<Rule> original=new ArrayList<>(Arrays.asList(positive,a,implicit,b,negative));RuleIndex index=new RuleIndex("com.example.test",original);
        assertTrue(index.orderedSubscriptions);
        assertEquals(Arrays.asList(negative,a,b,implicit,positive),index.subscriptionRules);
        assertEquals(Arrays.asList(positive,a,implicit,b,negative),original);
        try{index.subscriptionRules.clear();fail();}catch(UnsupportedOperationException expected){}
    }
    @Test public void disabledAndOtherPackageOrdersDoNotChangeTheActivePackagePath()throws Exception{
        Rule disabled=parse(source(new JSONObject(),rule().put("order",-1))).rules.get(0);
        Rule legacy=enable(parse(source(new JSONObject(),rule())).rules.get(0),"legacy");
        Rule enabled=ordered(-1,"other");Rule other=new Rule("other","com.example.other",enabled.label,"",true,true,enabled.gkd);
        Rule nativeRule=new Rule("native","com.example.test","跳过广告","",true,true);
        RuleIndex index=new RuleIndex("com.example.test",Arrays.asList(disabled,legacy,other,nativeRule));
        assertFalse(index.orderedSubscriptions);assertEquals(Collections.singletonList(legacy),index.subscriptionRules);
        assertEquals(Collections.singletonList(nativeRule),index.nativeRules);
    }
    @Test public void invalidShadowedOrderCannotDisappearBehindAValidRuleOverride()throws Exception{
        for(Object value:new Object[]{JSONObject.NULL,"1",true,0.5,2147483648L,-2147483649L}){
            assertTrue(String.valueOf(value),parse(source(new JSONObject().put("order",value),rule().put("order",0))).rules.isEmpty());
            assertTrue(String.valueOf(value),parse(source(new JSONObject(),rule().put("order",value))).rules.isEmpty());
        }
    }
    @Test public void orderDoesNotEnableOtherSchedulingPrerequisiteOrActionFields()throws Exception{
        for(String field:Arrays.asList("priorityTime","forcedTime","preKeys","scopeKeys"))
            assertTrue(field,parse(source(new JSONObject(),rule().put("order",-1).put(field,1))).rules.isEmpty());
        assertTrue(parse(source(new JSONObject(),rule().put("order",-1).put("action","back"))).rules.isEmpty());
        JSONObject appOrder=source(new JSONObject(),rule().put("order",-1));
        appOrder.getJSONArray("apps").getJSONObject(0).put("order",1);assertTrue(parse(appOrder).rules.isEmpty());
    }
    @Test public void inheritanceAndSharingRemainInsideTheVersionedEnvelope()throws Exception{
        Rule timing=parse(source(new JSONObject().put("order",9).put("actionDelay",200),rule().put("order",-3))).rules.get(0);
        assertEquals("gkd-reference-v4",timing.gkd.json().getJSONObject("base").getString("engine"));assertEquals(200,timing.gkd.timing.actionDelay);
        RuleImport.Report shared=parse(source(new JSONObject().put("order",8),rule().put("key",0).put("actionMaximum",0),
                rule().put("key",1).put("actionMaximumKey",0).put("order",-1)));
        assertEquals(2,shared.rules.size());GkdSpec borrower=shared.rules.get(1).gkd;
        assertNotNull(borrower.sharing);assertEquals(0,borrower.timing.maximum);assertEquals(-1,borrower.order.value);
        assertEquals("gkd-reference-v5",borrower.json().getJSONObject("base").getString("engine"));
        assertNotNull(new GkdSharing.Runtime(shared.rules).state(shared.rules.get(1),0,1000));
        assertNull(new GkdSharing.Runtime(Collections.singletonList(shared.rules.get(1))).state(shared.rules.get(1),0,1000));
    }
    @Test public void importRoundTripStaysDisabledAndCannotDowngradeOrNestTheEnvelope()throws Exception{
        Rule r=parse(source(new JSONObject(),rule().put("order",-7))).rules.get(0);Config config=new Config();config.master=true;config.rules.add(r);config.enabledApps.add(r.packageName);
        Config restored=Config.fromImport(config.toJson().toString());assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);
        assertEquals(-7,restored.rules.get(0).gkd.order.value);assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
        config.rules.clear();config.rules.add(enable(r,"enabled-backup"));
        Config enabledBackup=Config.fromImport(config.toJson().toString());
        assertFalse(enabledBackup.master);assertTrue(enabledBackup.rules.get(0).enabled); // Existing native-backup contract, not external append.
        JSONObject wire=r.gkd.json();
        for(JSONObject invalid:Arrays.asList(r.gkd.json().put("engine","gkd-reference-v2"),r.gkd.json().put("base",wire),
                r.gkd.json().put("unknown",1),r.gkd.json().put("order",new JSONArray()),r.gkd.json().put("base",new JSONObject().put("selector","[text='跳过广告']")))){
            try{new GkdSpec(invalid);fail();}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void inputAndReturnedJsonDoNotMutateOrderOrContext()throws Exception{
        GkdSpec original=ordered(-4,"copy").gkd;JSONObject wire=original.json();GkdSpec snapshot=new GkdSpec(wire);
        wire.getJSONArray("order").getJSONObject(1).put("order",100);assertEquals(-4,snapshot.order.value);
        snapshot.order.json().getJSONObject(1).put("order",200);assertEquals(-4,snapshot.order.value);
        assertTrue(snapshot.contextMatches("com.example.test",null,1,100));
        assertFalse(snapshot.matches(new NodeSelector.Node(),"com.example.test",null,1,100));
    }
}
