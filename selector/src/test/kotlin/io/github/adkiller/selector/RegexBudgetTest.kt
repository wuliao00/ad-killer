package li.gkd.selector

import kotlin.test.*
import li.gkd.selector.property.RegexCompileResult
import li.gkd.selector.property.compileRegex

class RegexBudgetTest {
    @Test fun optimizedAndGeneralRegexesRespectSameBudget() {
        for (source in listOf("(?is).*skip.*", "[a-z]*skip[a-z]*")) {
            val regex = assertIs<RegexCompileResult.Success>(source.compileRegex())
            assertTrue(regex.matches("skip"))
            assertFalse(regex.matches("a".repeat(4097) + "skip"))
        }
    }
}
