package io.github.adkiller.learning;

import io.github.adkiller.core.WorkerRuntimeCounters;

/** Formal APK contains no proc/ART sampler. Unknown is never interpreted as a fast/safe result. */
public final class ComponentRuntimeProbe {
    private ComponentRuntimeProbe(){}
    public static WorkerRuntimeCounters capture(){return WorkerRuntimeCounters.UNKNOWN;}
}
