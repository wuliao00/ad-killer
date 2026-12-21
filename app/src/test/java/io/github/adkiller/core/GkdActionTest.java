package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

/** Opt-in full-semantics gate: non-click actions import only with the explicit flag. */
public final class GkdActionTest {
    private static String source(String action) {
        return "{apps:[{id:'com.example.test',groups:[{key:1,rules:[{key:7,matches:\"[text='跳过广告']\",action:" + action + "}]}]}]}";
    }
    @Test public void nonClickActionsAreRefusedByDefault() throws Exception {
        for (String action : new String[]{"'clickCenter'", "'clickNode'", "'longClick'", "'back'", "'none'"}) {
            RuleImport.Report r = RuleImport.parseForApps(source(action), Collections.emptyList(), null, SnapshotSelectors::validate);
            assertTrue(action, r.rules.isEmpty());
            assertEquals(action, 1, r.reasons.getOrDefault("非控件 click 动作不执行", 0).intValue());
        }
    }
    @Test public void explicitOptInImportsSupportedActionsDisabled() throws Exception {
        for (String action : new String[]{"'clickCenter'", "'clickNode'", "'longClick'", "'longClickNode'", "'longClickCenter'", "'back'", "'none'"}) {
            RuleImport.Report r = RuleImport.parseForApps(source(action), Collections.emptyList(), null, SnapshotSelectors::validate, true);
            assertEquals(action, 1, r.rules.size());
            Rule rule = r.rules.get(0);
            assertFalse(action, rule.enabled);
            assertEquals(action.replace("'", ""), rule.gkd.action);
        }
    }
    @Test public void swipeUnknownAndNonStringActionsNeverImport() throws Exception {
        for (String action : new String[]{"'swipe'", "'teleport'", "42", "null"}) {
            RuleImport.Report r = RuleImport.parseForApps(source(action), Collections.emptyList(), null, SnapshotSelectors::validate, true);
            assertTrue(action, r.rules.isEmpty());
        }
    }
    @Test public void clickRulesKeepHistoricalBehaviourWithAndWithoutOptIn() throws Exception {
        RuleImport.Report off = RuleImport.parseForApps(source("'click'"), Collections.emptyList(), null, SnapshotSelectors::validate);
        RuleImport.Report on = RuleImport.parseForApps(source("'click'"), Collections.emptyList(), null, SnapshotSelectors::validate, true);
        assertEquals(off.rules.size(), on.rules.size());
        if (!on.rules.isEmpty()) assertEquals("click", on.rules.get(0).gkd.action);
    }
    @Test public void externalFilesCanNeverEnableFullSemantics() throws Exception {
        Config local = new Config();
        local.fullSemantics = true;
        assertTrue(Config.fromJson(local.toJson().toString()).fullSemantics);
        assertFalse(Config.fromImport(local.toJson().toString()).fullSemantics);
        assertFalse(new Config().fullSemantics);
    }
}
