package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import org.junit.Test;
import static org.junit.Assert.*;

public final class UiLanguageTest {
    @Test public void supportedChoicesAreExplicitAndRoundTrip(){
        assertEquals(4,UiLanguage.values().length);
        for(UiLanguage language:UiLanguage.values()){
            assertEquals(language,UiLanguage.selection(language.tag));assertEquals(language,UiLanguage.fromStored(language.tag));
        }
        assertEquals(UiLanguage.CHINESE,UiLanguage.selection("zh-Hans"));
    }
    @Test public void invalidStorageFallsBackButSelectionRejectsArbitraryTags(){
        for(String invalid:new String[]{null,"fr","en-US","en,ja","en\n","../en","", "SYSTEM"}){
            assertEquals(UiLanguage.SYSTEM,UiLanguage.fromStored(invalid));
            if("".equals(invalid))continue;
            try{UiLanguage.selection(invalid);fail();}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void languageIsNotAConfigOrRuleMutation()throws Exception{
        Config c=new Config();c.master=true;c.enabledApps.add("com.example.video");c.whitelist.add("com.example.safe");
        c.rules.add(new Rule("unchanged","com.example.video","跳过广告","com.example.video:id/skip",true));
        String before=c.toJson().toString();
        for(UiLanguage value:UiLanguage.values()){
            UiLanguage.selection(value.tag);
            assertEquals(before,c.toJson().toString());
        }
        assertFalse(before.contains("ui_language"));assertFalse(before.contains("zh-Hans"));
    }
}
