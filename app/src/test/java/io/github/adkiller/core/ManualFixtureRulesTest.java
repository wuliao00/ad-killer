package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Imports the actual human-supplied fixture pack, not a different inline sample. */
public final class ManualFixtureRulesTest {
    private RuleImport.Report parse()throws Exception{
        File file=new File("docs/manual-fixture-rules.json");
        if(!file.isFile())file=new File("../docs/manual-fixture-rules.json");
        try(FileInputStream input=new FileInputStream(file);ByteArrayOutputStream output=new ByteArrayOutputStream()){
            byte[] bytes=new byte[1024];int count;
            while((count=input.read(bytes))!=-1){
                if(output.size()+count>16384)throw new AssertionError("Oversized manual fixture pack");
                output.write(bytes,0,count);
            }
            return RuleImport.parseForApps(new String(output.toByteArray(),StandardCharsets.UTF_8),Collections.emptyList(),null,SnapshotSelectors::validate);
        }
    }
    @Test public void shippedPackImportsOnlyThreeDisabledFixtureRules()throws Exception{
        RuleImport.Report report=parse();assertEquals(3,report.rules.size());
        String[] targets={"skip","skip_second","skip_third"};
        for(int i=0;i<3;i++){
            Rule rule=report.rules.get(i);assertEquals("io.github.adkiller.fixture",rule.packageName);assertFalse(rule.enabled);
            assertNotNull(rule.gkd);assertNotNull(rule.gkd.prerequisites);assertEquals(i,rule.gkd.prerequisites.key);
            assertTrue(rule.gkd.expression().contains("[vid='"+targets[i]+"']"));
        }
    }
    @Test public void shippedPackDoesNotGrantAdvancedConsentAndRequiresLastDirectPredecessor()throws Exception{
        RuleImport.Report report=parse();Config config=new Config();config.rules.addAll(report.rules);
        Config imported=Config.fromImport(config.toJson().toString());
        assertFalse(imported.master);assertFalse(imported.privileged);assertTrue(imported.advancedApps.isEmpty());
        for(Rule rule:imported.rules)assertFalse(rule.enabled);
        List<Rule> enabled=new ArrayList<>();
        for(Rule rule:report.rules)enabled.add(new Rule(rule.id,rule.packageName,rule.label,rule.viewId,true,true,rule.gkd));
        GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(enabled);
        assertTrue(runtime.eligible(enabled.get(0)));assertFalse(runtime.eligible(enabled.get(1)));assertFalse(runtime.eligible(enabled.get(2)));
        runtime.accepted(enabled.get(0));assertTrue(runtime.eligible(enabled.get(1)));assertFalse(runtime.eligible(enabled.get(2)));
        runtime.accepted(enabled.get(1));assertTrue(runtime.eligible(enabled.get(2)));assertFalse(runtime.eligible(enabled.get(1)));
        runtime.clear();assertFalse(runtime.eligible(enabled.get(2)));
    }
}
