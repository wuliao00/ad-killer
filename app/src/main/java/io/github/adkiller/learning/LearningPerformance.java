package io.github.adkiller.learning;

import io.github.adkiller.core.*;

/** Process-local anonymous manual-worker diagnostics. No Context, image, persistence or IPC. */
public final class LearningPerformance {
    private static final ComponentPerformanceWindow COMPONENTS=new ComponentPerformanceWindow();
    private LearningPerformance(){}
    public static void componentCompleted(WorkTiming timing,RoiComponents.Result result,boolean callbackEligible){
        COMPONENTS.record(timing,result,callbackEligible);
    }
    public static ComponentPerformanceWindow.Snapshot components(){return COMPONENTS.snapshot();}
    public static void clear(){COMPONENTS.clear();}
}
