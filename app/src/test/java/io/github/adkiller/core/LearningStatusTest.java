package io.github.adkiller.core;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.HashSet;

public final class LearningStatusTest {
    @Test public void exactDiagnosticsAreUniqueAndNeverControlCapture(){
        HashSet<String> seen=new HashSet<>();
        for(LearningStatus status:LearningStatus.values())if(status.diagnostic!=null){
            assertTrue(seen.add(status.diagnostic));assertSame(status,LearningStatus.forDisplay(status.diagnostic));
        }
        assertEquals(33,seen.size());assertEquals(35,LearningStatus.values().length);
        assertNull(LearningStatus.UNKNOWN.diagnostic);assertNull(LearningStatus.DIMENSION_MISMATCH.diagnostic);
    }
    @Test public void boundedDimensionDiagnosticIsRecognizedWithoutReturningRawNumbers(){
        for(String input:new String[]{"截图 2560×1440 与节点窗口 1000×2000 尺寸不一致或超出像素预算，未保留",
                "截图 1×1 与节点窗口 8192×8192 尺寸不一致或超出像素预算，未保留"}){
            assertSame(LearningStatus.DIMENSION_MISMATCH,LearningStatus.forDisplay(input));
        }
    }
    @Test public void arbitraryPrefixesSuffixesMalformedDimensionsAndTranslatedTextAreUnknown(){
        for(String input:new String[]{null,"","已暂停","已暂停 · 请在 15 秒内切换至已选应用\n"," 定格已就绪 · 60 秒内打开预览",
                "定格已就绪 · 60 秒内打开预览 extra","Frozen frame ready. Open the preview within 60 seconds.",
                "截图 0×1 与节点窗口 1×1 尺寸不一致或超出像素预算，未保留",
                "截图 -1×1 与节点窗口 1×1 尺寸不一致或超出像素预算，未保留",
                "截图 100000×1 与节点窗口 1×1 尺寸不一致或超出像素预算，未保留",
                "截图 1.5×1 与节点窗口 1×1 尺寸不一致或超出像素预算，未保留",
                "截图 １×１ 与节点窗口 1×1 尺寸不一致或超出像素预算，未保留",
                "截图 1×1 与节点窗口 1×1 尺寸不一致或超出像素预算，未保留\n",new String(new char[10000]).replace('\0','x')})
            assertSame(String.valueOf(input),LearningStatus.UNKNOWN,LearningStatus.forDisplay(input));
    }
    @Test public void decodingDoesNotRewriteRawServiceStatusOrItsTimingLiterals(){
        String raw=LearningStatus.ARMED.diagnostic;for(int i=0;i<20;i++)assertSame(LearningStatus.ARMED,LearningStatus.forDisplay(raw));
        assertEquals("已暂停 · 请在 15 秒内切换至已选应用",raw);
        assertEquals("定格已就绪 · 60 秒内打开预览",LearningStatus.READY.diagnostic);
        assertEquals("窗口级截图学习需要 Android 14+；不会降级为整屏采集",LearningStatus.UNSUPPORTED_ARM.diagnostic);
    }
}
