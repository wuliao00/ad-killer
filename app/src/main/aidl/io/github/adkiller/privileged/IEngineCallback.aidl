package io.github.adkiller.privileged;

oneway interface IEngineCallback {
    void onState(String state);
    void onAttempt(String packageName, boolean accepted);
}
