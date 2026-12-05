package io.github.adkiller.core;

import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;

public final class EngineStatusTest {
    @Test public void knownDiagnosticsAreUniqueAndExact(){
        HashSet<String> seen=new HashSet<>();
        for(EngineStatus status:EngineStatus.values()){
            if(status==EngineStatus.UNKNOWN)continue;
            assertNotNull(status.diagnostic);assertTrue(seen.add(status.diagnostic));
            assertSame(status,EngineStatus.forDisplay(status.diagnostic));
        }
        assertEquals(18,seen.size());assertNull(EngineStatus.UNKNOWN.diagnostic);
    }
    @Test public void prefixesSuffixesAndLocalizedStringsAreNotRecognized(){
        for(String value:new String[]{null,"","运行中","运行中 · unknown","正在连接","Running · Shizuku privileged engine",
                "実行中 · Shizuku 特権エンジン","运行中 · Shizuku 特权引擎\n"," 运行中 · Shizuku 特权引擎","Shizuku 已断开 · 已暂停 extra"})
            assertSame(EngineStatus.UNKNOWN,EngineStatus.forDisplay(value));
    }
    @Test public void inputAndDiagnosticValuesStayUnchanged(){
        String running=EngineStatus.RUNNING.diagnostic;
        for(int i=0;i<20;i++)assertSame(EngineStatus.RUNNING,EngineStatus.forDisplay(running));
        assertEquals("运行中 · Shizuku 特权引擎",running);
        assertEquals("连接失败 · 系统不兼容或其他 UI 自动化工具占用，请手动切换无障碍引擎",EngineStatus.INCOMPATIBLE.diagnostic);
    }
}
