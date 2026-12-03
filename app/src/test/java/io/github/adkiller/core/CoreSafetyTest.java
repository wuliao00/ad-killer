package io.github.adkiller.core;

import org.junit.Test;

public final class CoreSafetyTest {
    @Test public void exactLabelsAndSensitiveActions() { SafetyChecks.labels(); }
    @Test public void explicitOptInAndWhitelist() { SafetyChecks.packageScope(); }
    @Test public void packageScopedLiteralRules() { SafetyChecks.literalRules(); }
    @Test public void smallUpperRightOnly() { SafetyChecks.geometry(); }
    @Test public void oneAttemptPerForegroundWindow() { SafetyChecks.sessions(); }
    @Test public void json5CompilerAndOutcomeEvidence() throws Exception { SafetyChecks.json5SelectorsAndOutcomes(); }
    @Test public void ruleFormatAdapters() throws Exception { SafetyChecks.externalImports(); }
    @Test public void contextualPauseSafety() throws Exception { SafetyChecks.pauseScenes(); }
    @Test public void eventDrivenScanBudget() { SafetyChecks.scanBudgets(); }
    @Test public void boundedAtomicImports() throws Exception { SafetyChecks.configuration(); }
}
