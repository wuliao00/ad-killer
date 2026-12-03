package io.github.adkiller.selector

import kotlin.test.*

class SelectorSyntaxTest {
    @Test fun acceptsReferenceRelationsAndFunctions() {
        assertTrue(SelectorSyntax.validate("@TextView[text='跳过'] < FrameLayout[childCount>1]").contains("TextView"))
        assertTrue(SelectorSyntax.validate("[text.length<10 && (text*='跳过' || desc='Skip ad')]").isNotEmpty())
    }
    @Test fun rawQuotedBracketsDoNotCountAsNesting() {
        assertTrue(SelectorSyntax.validate("[text=`[(`]").isNotEmpty())
    }
    @Test fun rejectsIncompleteAndExcessiveInputs() {
        assertFails { SelectorSyntax.validate("[text='跳过'") }
        assertFails { SelectorSyntax.validate("[".repeat(30) + "]".repeat(30)) }
        assertFails { SelectorSyntax.validate("x".repeat(4097)) }
    }
    @Test fun rejectsBacktrackingOnlyRegexFeatures() {
        assertFails { SelectorSyntax.validate("[text~='(a)\\\\1']") }
        assertFails { SelectorSyntax.validate("[text~='(?=a)a']") }
    }
    @Test fun preservesLinearTimeRegexSubset() {
        assertTrue(SelectorSyntax.validate("[text~='(?is).*skip.*']").isNotEmpty())
    }
}
