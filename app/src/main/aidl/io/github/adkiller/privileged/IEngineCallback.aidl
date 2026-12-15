package io.github.adkiller.privileged;

interface IEngineCallback {
    oneway void onState(String state);
    oneway void onAttempt(String packageName, boolean accepted);
    // Anonymous in-memory counters only, never package names/node text/images.
    oneway void onPerformance(long cpu, long wall, int tier, int nodes, int queries, long events, long rejected, boolean memoHit);
    // Synchronous final authorization; no node text or screen tree crosses this boundary.
    boolean mayClick(String packageName, long configVersion);
}
