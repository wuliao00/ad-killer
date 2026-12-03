package io.github.adkiller.privileged;

interface IEngineCallback {
    oneway void onState(String state);
    oneway void onAttempt(String packageName, boolean accepted);
    // Synchronous final authorization; no node text or screen tree crosses this boundary.
    boolean mayClick(String packageName, long configVersion);
}
