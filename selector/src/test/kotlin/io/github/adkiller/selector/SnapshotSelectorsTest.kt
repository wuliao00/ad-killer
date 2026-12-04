package io.github.adkiller.selector

import kotlin.test.*

class SnapshotSelectorsTest {
    private fun attrs(name: String, text: String? = null) = mutableMapOf<String, Any?>(
        "id" to null, "vid" to null, "name" to name, "text" to text, "desc" to null,
        "clickable" to (text != null), "focusable" to false, "checkable" to false, "checked" to false,
        "editable" to false, "longClickable" to false, "visibleToUser" to true,
        "left" to 800, "top" to 20, "right" to 950, "bottom" to 80, "width" to 150, "height" to 60,
    )
    private fun tree() = listOf(
        SnapshotSelectors.Node(-1, attrs("android.widget.FrameLayout")),
        SnapshotSelectors.Node(0, attrs("android.widget.TextView", "fixture-marker")),
        SnapshotSelectors.Node(0, attrs("android.widget.Button", "跳过广告")),
    )
    @Test fun executesRelationsAndMarkedTargets() {
        val expression = "@Button[text='跳过广告'] <n FrameLayout[childCount=2]"
        assertContentEquals(intArrayOf(2), SnapshotSelectors.find(expression, tree(), 10000, 50000000))
        assertContentEquals(intArrayOf(), SnapshotSelectors.find("@Button[text='跳过广告'] <n FrameLayout[childCount=3]", tree(), 10000, 50000000))
        // Bare < is child offset 1, not any child. Do not rewrite upstream relation semantics.
        assertContentEquals(intArrayOf(), SnapshotSelectors.find("@Button[text='跳过广告'] < FrameLayout[childCount=2]", tree(), 10000, 50000000))
        assertContentEquals(intArrayOf(0), SnapshotSelectors.find("Button[text='跳过广告'] <n @FrameLayout[childCount=2]", tree(), 10000, 50000000))
    }
    @Test fun supportsTypedFunctionsAndParentNavigation() {
        assertContentEquals(intArrayOf(2), SnapshotSelectors.find("[text.length=4 && parent.childCount=2 && index=1 && depth=1]", tree(), 10000, 50000000))
        assertContentEquals(intArrayOf(2), SnapshotSelectors.find("[text~='.*广告' && parent.getChild(0).text='fixture-marker']", tree(), 10000, 50000000))
    }
    @Test fun rejectsUnknownSemanticsAndIncompleteSnapshots() {
        assertFailsWith<IllegalArgumentException> { SnapshotSelectors.validate("[") }
        assertFailsWith<IllegalArgumentException> { SnapshotSelectors.validate("* < ".repeat(130) + "*") }
        for (s in listOf("[unknown=null]", "[text.unknown()=null]", "[enabled=true]")) assertFails { SnapshotSelectors.validate(s) }
        val duplicate=SnapshotSelectors.Node(0,attrs("x"))
        assertFails { SnapshotSelectors.find("*", listOf(SnapshotSelectors.Node(-1,attrs("x")),duplicate,duplicate),1000,50000000) }
        assertFails { SnapshotSelectors.find("*", listOf(SnapshotSelectors.Node(0, attrs("x"))), 1000, 50000000) }
        assertFails { SnapshotSelectors.find("*", listOf(SnapshotSelectors.Node(-1, mapOf("name" to "x"))), 1000, 50000000) }
        assertFails { SnapshotSelectors.find("*", listOf(SnapshotSelectors.Node(-1, attrs("x", "x".repeat(1025)))), 1000, 50000000) }
    }
    @Test fun snapshotCopiesAttributesAndDiscardsAllOnBudgetExhaustion() {
        val a=attrs("Button", "跳过广告");val node=SnapshotSelectors.Node(-1,a);a["text"]="changed"
        assertContentEquals(intArrayOf(0), SnapshotSelectors.find("[text='跳过广告']", listOf(node), 1000, 50000000))
        assertTrue(SnapshotSelectors.find("[text!=null]", tree(), 1, 50000000).isEmpty())
        assertTrue(SnapshotSelectors.find("[text!=null]", tree(), 10000, 1).isEmpty())
    }
    @Test fun orderedFullSearchRefusesIncompleteEarlierRulesInsteadOfReturningAMiss() {
        assertContentEquals(intArrayOf(2), SnapshotSelectors.findComplete("[text='跳过广告']", tree(), 10000, 150000000))
        assertContentEquals(intArrayOf(), SnapshotSelectors.findComplete("[text='absent']", tree(), 10000, 150000000))
        assertFailsWith<IllegalStateException> { SnapshotSelectors.findComplete("[text!=null]", tree(), 1, 150000000) }
        assertFailsWith<IllegalStateException> { SnapshotSelectors.findComplete("[text!=null]", tree(), 10000, 1) }
    }

}
