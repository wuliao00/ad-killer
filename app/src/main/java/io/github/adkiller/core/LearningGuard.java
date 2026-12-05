package io.github.adkiller.core;

import java.util.Set;

/** Shared authorization gate for screenshot collection and preview/draft creation. */
public final class LearningGuard {
    private LearningGuard() {}
    public static boolean allowed(String pkg,String own,Set<String> enabled,Set<String> whitelist,
                                  boolean paused,boolean ordinary,boolean consented,boolean unlocked,boolean sameRevision) {
        return paused && ordinary && consented && unlocked && sameRevision
                && Policy.allowedPackage(pkg,own,enabled,whitelist);
    }
}
