package io.github.adkiller.privileged;
import io.github.adkiller.privileged.IEngineCallback;

interface IPrivilegedEngine {
    // Shizuku's documented reserved destroy transaction (MIT-licensed API demo).
    void destroy() = 16777114;
    oneway void configure(String json, long configVersion, IEngineCallback callback) = 1;
    oneway void stop() = 2;
    oneway void manualBack() = 3;
}
