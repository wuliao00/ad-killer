package io.github.adkiller.core;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HistoryLogTest {
    private JSONObject row(boolean success)throws Exception{
        return new JSONObject().put("time",1700000000000L).put("package","com.example.video").put("success",success);
    }
    private HistoryLog.Result read(JSONObject...rows){
        JSONArray array=new JSONArray();for(JSONObject row:rows)array.put(row);return HistoryLog.read(array.toString());
    }
    private void invalid(String source){
        HistoryLog.Result result=HistoryLog.read(source);assertFalse(result.readable);assertTrue(result.entries.isEmpty());
    }
    @Test public void onlyKnownVerificationDistinguishesConfirmedAndUnconfirmed()throws Exception{
        HistoryLog.Result result=read(row(true).put("verification","two-absence-v1"),row(false).put("verification","two-absence-v1"));
        assertTrue(result.readable);assertEquals(2,result.entries.size());
        assertSame(HistoryLog.Outcome.CONFIRMED,result.entries.get(0).outcome);
        assertSame(HistoryLog.Outcome.UNCONFIRMED,result.entries.get(1).outcome);
        assertEquals(1700000000000L,result.entries.get(0).time);assertEquals("com.example.video",result.entries.get(0).packageName);
    }
    @Test public void legacyAcceptedDoesNotBecomeConfirmed()throws Exception{
        HistoryLog.Result result=read(row(true),row(false));assertTrue(result.readable);
        assertSame(HistoryLog.Outcome.LEGACY_ACCEPTED,result.entries.get(0).outcome);
        assertSame(HistoryLog.Outcome.LEGACY_REJECTED,result.entries.get(1).outcome);
    }
    @Test public void futureMissingOrMistypedSchemesNeverBecomeConfirmed()throws Exception{
        for(Object value:new Object[]{"two-absence-v2","two-absence-v1 ",true,4,new JSONObject(),JSONObject.NULL}){
            HistoryLog.Result result=read(row(true).put("verification",value));assertTrue(result.readable);
            assertSame(HistoryLog.Outcome.UNKNOWN,result.entries.get(0).outcome);
        }
    }
    @Test public void malformedFieldsDiscardAllPartialRowsWithoutCoercing()throws Exception{
        for(String field:new String[]{"time","package","success"}){
            JSONObject broken=row(true);broken.remove(field);
            invalid(new JSONArray().put(row(true)).put(broken).toString());
        }
        for(Object success:new Object[]{"true",1,JSONObject.NULL})invalid(new JSONArray().put(row(true).put("success",success)).toString());
        for(Object time:new Object[]{"1700000000000",1.5,-1,253402300800000L,JSONObject.NULL})
            invalid(new JSONArray().put(row(true).put("time",time)).toString());
        for(Object pkg:new Object[]{"com.*","com.example.video\n",42,JSONObject.NULL})
            invalid(new JSONArray().put(row(true).put("package",pkg)).toString());
    }
    @Test public void boundedHistoryPreservesOrderAndNeverTruncatesIntoACompleteResult()throws Exception{
        JSONArray maximum=new JSONArray();for(int i=0;i<100;i++)maximum.put(row(i%2==0).put("time",i));
        HistoryLog.Result result=HistoryLog.read(maximum.toString());assertTrue(result.readable);assertEquals(100,result.entries.size());
        assertEquals(0,result.entries.get(0).time);assertEquals(99,result.entries.get(99).time);
        maximum.put(row(true));invalid(maximum.toString());
        invalid(" ".repeat(65537));
    }
    @Test public void nestedOrTrailingDocumentsRejectWithBoundedParser()throws Exception{
        invalid("[".repeat(20000)+"]".repeat(20000));
        // Comments or unquoted tokens must not hide nesting from an independent pre-scan.
        invalid("[/*\"*/"+"[".repeat(20000)+"]".repeat(20000)+"]");
        for(String source:new String[]{"","{}","true","null","[1]","[{}]","[] true","[] []","[", "[\"unterminated]"})invalid(source);
        // Balanced braces, escaped quotes and backslashes in irrelevant strings are not structure.
        JSONObject row=row(true).put("note","[{\\\"nested\\\":[]}]{}");
        assertTrue(read(row).readable);
        assertTrue(HistoryLog.read("  [] \n").readable);
    }
    @Test public void emptyAndUnreadableAreDistinctAndResultsCannotBeMutated()throws Exception{
        assertTrue(HistoryLog.read(null).readable);assertTrue(HistoryLog.read(null).entries.isEmpty());
        assertTrue(HistoryLog.read("[]").readable);invalid("garbled");
        HistoryLog.Result snapshot=read(row(true));
        try{snapshot.entries.clear();fail();}catch(UnsupportedOperationException expected){}
    }
    @Test public void readDoesNotMutateRawDataOrTreatExtraFieldsAsPermission()throws Exception{
        JSONObject data=row(true).put("action","click").put("label","跳过广告").put("verification","future");
        String source=new JSONArray().put(data).toString();String before=data.toString();
        HistoryLog.Result result=HistoryLog.read(source);assertTrue(result.readable);assertEquals(before,data.toString());
        assertSame(HistoryLog.Outcome.UNKNOWN,result.entries.get(0).outcome);
    }
}
