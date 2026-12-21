package io.github.adkiller.core;

import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ImportReportDisplayTest {
    private RuleImport.Report report()throws Exception{
        return RuleImport.parseForApps("{name:'原始来源',version:652,globalGroups:[{key:1}],apps:[{id:'com.example.video',groups:[{rules:[\"[text='跳过广告']\",{matches:\"[text='跳过广告']\",scopeKeys:[0]}]}]}]}",
                Collections.singleton("com.example.video"),Collections.singleton("com.example.video"),SnapshotSelectors::validate);
    }
    private JSONObject data()throws Exception{return report().summary();}
    private void invalid(String source){
        ImportReportDisplay.Result result=ImportReportDisplay.read(source);
        assertEquals(ImportReportDisplay.State.UNREADABLE,result.state);
        assertEquals(0,result.apps+result.groups+result.considered+result.converted+result.skipped);
        assertTrue(result.reasons.isEmpty());assertTrue(result.packages.isEmpty());assertEquals("",result.sourceName);
    }
    @Test public void actualReportHasLocalizedCategoriesButDoesNotInventAdditiveTotals()throws Exception{
        RuleImport.Report report=report();String raw=report.summary().toString();ImportReportDisplay.Result view=ImportReportDisplay.read(raw);
        assertEquals(ImportReportDisplay.State.READABLE,view.state);assertEquals("原始来源",view.sourceName);assertEquals(652,view.sourceVersion);
        assertEquals(ImportReportDisplay.Format.GKD_REFERENCE,view.format);assertEquals(ImportReportDisplay.Filter.LAUNCHABLE,view.filter);
        assertEquals(1,view.apps);assertEquals(1,view.groups);assertEquals(2,view.considered);assertEquals(1,view.converted);assertEquals(2,view.skipped);
        assertEquals(Integer.valueOf(1),view.reasons.get(ImportReportDisplay.Reason.GLOBAL));
        assertEquals(Integer.valueOf(1),view.reasons.get(ImportReportDisplay.Reason.FIELDS));
        assertEquals(Integer.valueOf(1),view.packages.get("com.example.video"));
        assertEquals(raw,report.summary().toString());assertFalse(report.rules.get(0).enabled);
    }
    @Test public void exactReasonInventoryRejectsTranslatedPrefixesSuffixesAndUnknownText()throws Exception{
        String[] diagnostics={"全局组不转换为全应用点击","无效或非普通应用包名","不在本机可启动应用列表，未转换",
            "含未实现的条件/关联/版本名称/位置或动作链，整条跳过","含未实现的优先/强制调度或无效排序，整条跳过","非控件 click 动作不执行",
            "多节点 matches / anyMatches / 缺失选择器不降级","达到 2000 条容量，未静默截断","选择器或上下文超出已实现安全子集",
            "共享组含悬空/重复/多跳/重置差异/未实现条件或超预算，整组跳过","李跳跳包名哈希未解析或碰撞：不猜测包名",
            "李跳跳存在未支持的应用行为设置","李跳跳弹窗/条件动作尚不支持","李跳跳仅接收 =精确跳过文字，不扩大包含/ID/组合匹配"};
        assertEquals(ImportReportDisplay.Reason.SHARING,ImportReportDisplay.reason("共享组含悬空/重复/非法 key/重置差异/未实现条件或超预算，整组跳过"));
        assertEquals(diagnostics.length+1,ImportReportDisplay.Reason.values().length);
        Set<ImportReportDisplay.Reason> seen=EnumSet.noneOf(ImportReportDisplay.Reason.class);
        for(String diagnostic:diagnostics){
            ImportReportDisplay.Reason reason=ImportReportDisplay.reason(diagnostic);assertNotEquals(ImportReportDisplay.Reason.UNKNOWN,reason);assertTrue(seen.add(reason));
            assertEquals(ImportReportDisplay.Reason.UNKNOWN,ImportReportDisplay.reason(" "+diagnostic));
            assertEquals(ImportReportDisplay.Reason.UNKNOWN,ImportReportDisplay.reason(diagnostic+"\n"));
        }
        assertEquals(ImportReportDisplay.Reason.UNKNOWN,ImportReportDisplay.reason(null));
        assertEquals(ImportReportDisplay.Reason.UNKNOWN,ImportReportDisplay.reason("Unsupported action"));
    }
    @Test public void unknownReasonsAggregateWithoutRetainingArbitraryReasonStrings()throws Exception{
        JSONObject data=data();data.put("reasons",new JSONObject().put("secret text",3).put("other text",4)).put("skipped",7);
        ImportReportDisplay.Result result=ImportReportDisplay.read(data.toString());
        assertEquals(ImportReportDisplay.State.READABLE,result.state);assertEquals(1,result.reasons.size());
        assertEquals(Integer.valueOf(7),result.reasons.get(ImportReportDisplay.Reason.UNKNOWN));
        assertFalse(result.reasons.toString().contains("secret"));
        data.put("reasons",new JSONObject().put("a",Integer.MAX_VALUE).put("b",1)).put("skipped",Integer.MAX_VALUE);invalid(data.toString());
    }
    @Test public void absentUnreadableAndGenuinelyEmptyReportsRemainDistinct()throws Exception{
        assertEquals(ImportReportDisplay.State.ABSENT,ImportReportDisplay.read(null).state);
        for(String raw:new String[]{"","{}","[]","null","true","garbled","{} []"})invalid(raw);
        RuleImport.Report empty=RuleImport.parse("{apps:[]}",Collections.emptyList());
        ImportReportDisplay.Result result=ImportReportDisplay.read(empty.summary().toString());
        assertEquals(ImportReportDisplay.State.READABLE,result.state);assertEquals(0,result.converted+result.skipped);
        assertTrue(result.reasons.isEmpty());
    }
    @Test public void formatsAndFiltersAreExactEnumsWithUnknownFallbacks()throws Exception{
        String[] names={"净启备份","李跳跳 JSON（保守子集）","GKD JSON/JSON5（有界单节点条件子集）","GKD JSON/JSON5（有界节点/关系选择器；订阅条件子集）"};
        ImportReportDisplay.Format[] expected={ImportReportDisplay.Format.NATIVE,ImportReportDisplay.Format.LTT,ImportReportDisplay.Format.GKD_LEGACY,ImportReportDisplay.Format.GKD_REFERENCE};
        for(int i=0;i<names.length;i++)assertEquals(expected[i],ImportReportDisplay.read(data().put("format",names[i]).toString()).format);
        ImportReportDisplay.Result unknown=ImportReportDisplay.read(data().put("format","arbitrary unknown").put("packageFilter","arbitrary filter").toString());
        assertEquals(ImportReportDisplay.State.READABLE,unknown.state);assertEquals(ImportReportDisplay.Format.UNKNOWN,unknown.format);assertEquals(ImportReportDisplay.Filter.UNKNOWN,unknown.filter);
        assertEquals(ImportReportDisplay.Filter.ALL_STATIC,ImportReportDisplay.read(data().put("packageFilter","不筛选应用（静态兼容性评估）").toString()).filter);
    }
    @Test public void malformedAndMissingFieldsRejectWholeReportWithoutNumberCoercion()throws Exception{
        for(String field:new String[]{"format","sourceName","sourceVersion","packageFilter","apps","groups","considered","converted","skipped","reasons","packages","decodedUtf8Sha256"}){
            JSONObject missing=data();missing.remove(field);invalid(missing.toString());
            invalid(data().put(field,JSONObject.NULL).toString());
        }
        for(String field:new String[]{"apps","groups","considered","converted","skipped"})
            for(Object n:new Object[]{-1,"1",true,1.5,2147483648L})invalid(data().put(field,n).toString());
        invalid(data().put("converted",io.github.adkiller.data.Config.MAX_RULES+1).toString());invalid(data().put("sourceVersion","652").toString());
        invalid(data().put("format",false).toString());invalid(data().put("sourceName",new JSONArray()).toString());
        invalid(data().put("skipped",100).toString());
        for(String hash:new String[]{"x".repeat(64),"a".repeat(65),"A".repeat(64)})invalid(data().put("decodedUtf8Sha256",hash).toString());
    }
    @Test public void packageKeysAndCountsStayBoundedAndSnapshotsAreImmutable()throws Exception{
        for(String pkg:new String[]{"com.*","android","com.example\n"})invalid(data().put("packages",new JSONObject().put(pkg,1)).toString());
        for(Object count:new Object[]{-1,io.github.adkiller.data.Config.MAX_RULES+1,true,"1",1.5})invalid(data().put("packages",new JSONObject().put("com.example.video",count)).toString());
        invalid(data().put("packages",new JSONObject().put("com.example.video",2)).toString());
        JSONObject source=data();String before=source.toString();ImportReportDisplay.Result result=ImportReportDisplay.read(before);
        try{result.packages.clear();fail();}catch(UnsupportedOperationException expected){}
        try{result.reasons.clear();fail();}catch(UnsupportedOperationException expected){}
        source.getJSONObject("packages").put("com.example.other",10);assertEquals(1,result.packages.size());assertEquals(before,data().toString());
    }
    @Test public void boundedParserRejectsOversizeDeepDuplicateAndTrailingDocuments()throws Exception{
        invalid(" ".repeat(65537));invalid("[".repeat(10000)+"]".repeat(10000));
        invalid("{\"apps\":1,\"apps\":2}");invalid(data().toString()+" true");
        invalid(data().put("sourceName","x".repeat(121)).toString());
        invalid(data().put("reasons",new JSONObject().put("x".repeat(201),2)).toString());
        JSONObject reasons=new JSONObject();for(int i=0;i<65;i++)reasons.put("unknown-"+i,1);
        invalid(data().put("reasons",reasons).put("skipped",65).toString());
        JSONObject packages=new JSONObject();for(int i=0;i<=io.github.adkiller.data.Config.MAX_RULES;i++)packages.put("com.example.p"+i,1);
        invalid(data().put("packages",packages).toString());
        invalid(data().put("future",Json5.parse("[".repeat(7)+"0"+"]".repeat(7))).toString());
    }
    @Test public void printableSourceDataIsNotTranslatedAndControlsAreDisplayOnlyReplacements()throws Exception{
        String name="原始来源\n\t\u202e<b>literal</b>\u2028\ud83d\ude00";
        JSONObject data=data().put("sourceName",name);String before=data.toString();
        ImportReportDisplay.Result result=ImportReportDisplay.read(before);assertEquals(ImportReportDisplay.State.READABLE,result.state);
        assertEquals("原始来源\ufffd\ufffd\ufffd<b>literal</b>\ufffd\ud83d\ude00",result.sourceName);
        assertEquals(before,data.toString());assertEquals(name,data.getString("sourceName"));
        assertEquals("\ufffd",ImportReportDisplay.read(data().put("sourceName","\ud800").toString()).sourceName);
    }
    @Test public void legacyLttAndNativeProducerSummariesDoNotNeedFabricatedGkdPackageTotals()throws Exception{
        RuleImport.Report ltt=RuleImport.parse("[{'com.example.video':{keywords:['=跳过']}}]",Collections.singleton("com.example.video"));
        assertEquals(1,ltt.rules.size());ImportReportDisplay.Result result=ImportReportDisplay.read(ltt.summary().toString());
        assertEquals(ImportReportDisplay.State.READABLE,result.state);assertEquals(ImportReportDisplay.Format.LTT,result.format);
        assertTrue(result.packages.isEmpty());assertEquals(0,result.considered);assertEquals(1,result.converted);
        io.github.adkiller.data.Config config=new io.github.adkiller.data.Config();RuleImport.Report nativeReport=RuleImport.parse(config.toJson().toString(),Collections.emptyList());
        assertNotNull(nativeReport.nativeConfig);assertEquals(ImportReportDisplay.Format.NATIVE,ImportReportDisplay.read(nativeReport.summary().toString()).format);
    }
}
