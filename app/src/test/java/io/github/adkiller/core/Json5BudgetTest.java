package io.github.adkiller.core;

import org.json.JSONArray;
import org.junit.Test;
import static org.junit.Assert.*;

public final class Json5BudgetTest {
    @Test public void tighterDepthAndValueLimitsFailBeforeUnboundedDescent()throws Exception{
        assertTrue(Json5.parseBounded("[[[1]]]",100,3,10) instanceof JSONArray);
        reject("[[[1]]]",100,2,10);
        assertEquals(3,((JSONArray)Json5.parseBounded("[1,2,3]",100,3,4)).length());
        reject("[1,2,3]",100,3,3);reject("[true]",5,3,4);
        reject("[/*\"*/"+"[".repeat(20000)+"]".repeat(20000)+"]",65536,8,2048);
    }
    @Test public void invalidBudgetsCannotLoosenTheOriginalParser()throws Exception{
        for(int[] budget:new int[][]{{0,8,100},{Json5.MAX_BYTES+1,8,100},{100,0,100},{100,49,100},{100,8,0},{100,8,200001}}){
            try{Json5.parseBounded("[]",budget[0],budget[1],budget[2]);fail();}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void publicParserKeepsExistingCommentDepthAndTrailingDataRules()throws Exception{
        assertTrue(Json5.parse("/* source */ {name:'原始来源',apps:[],}") instanceof org.json.JSONObject);
        assertTrue(Json5.parse("[".repeat(10)+"1"+"]".repeat(10)) instanceof JSONArray);
        try{Json5.parse("[] []");fail();}catch(org.json.JSONException expected){}
    }
    private void reject(String source,int chars,int depth,int values)throws Exception{
        try{Json5.parseBounded(source,chars,depth,values);fail();}
        catch(org.json.JSONException|IllegalArgumentException expected){}
    }
}
