package io.github.adkiller.selector

import kotlin.test.*

class CompoundSelectorsTest {
    private fun node(parent: Int, text: String?) = SnapshotSelectors.Node(parent, mapOf(
        "id" to null, "vid" to null, "name" to "android.widget.Button", "text" to text, "desc" to null,
        "clickable" to true, "focusable" to false, "checkable" to false, "checked" to false,
        "editable" to false, "longClickable" to false, "visibleToUser" to true,
        "left" to 800, "top" to 20, "right" to 950, "bottom" to 80, "width" to 150, "height" to 60,
    ))
    private val tree = listOf(node(-1,null),node(0,"marker"),node(0,"跳过广告"))
    private val marker="[text='marker']";private val skip="[text='跳过广告']";private val missing="[text='missing']"
    private fun run(matches: List<String> = emptyList(), any: List<String> = emptyList(), exclude: List<String> = emptyList(),
                    excludeAll: List<String> = emptyList(), input: List<SnapshotSelectors.Node> = tree, ops: Int = 10000): Int =
        SnapshotSelectors.matchRuleWithClock(matches,any,exclude,excludeAll,input,ops,50000000) { 0L }

    @Test fun allMatchesMustExistAndTheLastQuerySelectsTarget() {
        assertEquals(2,run(matches=listOf(marker,skip)))
        assertEquals(1,run(matches=listOf(skip,marker)))
        assertEquals(-1,run(matches=listOf(missing,skip)))
        assertEquals(-1,run(matches=listOf(skip,missing)))
    }
    @Test fun anyMatchesUsesFirstSuccessfulQueryBeforeMatches() {
        assertEquals(1,run(any=listOf(missing,marker,skip)))
        assertEquals(2,run(any=listOf(marker),matches=listOf(skip)))
        assertEquals(-1,run(any=listOf(missing),matches=listOf(skip)))
        assertFailsWith<IllegalArgumentException>{run()}
    }
    @Test fun eitherExclusionListRejectsAnyHitInPinnedProductionSemantics() {
        assertEquals(-1,run(matches=listOf(skip),exclude=listOf(missing,marker)))
        assertEquals(-1,run(matches=listOf(skip),excludeAll=listOf(missing,marker)))
        assertEquals(2,run(matches=listOf(skip),exclude=listOf(missing),excludeAll=listOf(missing)))
    }
    @Test fun queryOrderIsRootThenDepthFirstNotSnapshotBreadthFirst() {
        val bfs=listOf(node(-1,null),node(0,null),node(0,"跳过广告"),node(1,"marker"))
        assertEquals(3,run(any=listOf("[text!=null]"),input=bfs))
        assertEquals(0,run(matches=listOf("*"),input=listOf(node(-1,"跳过广告"),node(0,"marker"))))
    }
    @Test fun rootOnlyQueriesNeverScanChildrenAndMarkedTargetsRemainTargets() {
        assertEquals(0,run(matches=listOf("[parent=null]")))
        assertEquals(-1,run(matches=listOf("[parent=null && text='marker']")))
        assertEquals(1,run(matches=listOf("@Button[text='marker'] <n Button[parent=null]")))
        assertEquals(0,run(matches=listOf("Button[text='marker'] <n @Button[parent=null]")))
    }
    @Test fun exhaustionInExclusionsIsNotAProvenMiss() {
        val input=listOf(node(-1,"跳过广告"))+(1..25).map{node(0,"other")}
        var tested=false
        for(budget in 10..200){
            val positive=try{run(matches=listOf(skip),input=input,ops=budget)}catch(incomplete:IllegalStateException){continue}
            assertEquals(0,positive)
            try{run(matches=listOf(skip),exclude=listOf(missing),input=input,ops=budget)}
            catch(incomplete:IllegalStateException){tested=true;break}
        }
        assertTrue(tested,"Expected a budget that completes positives but not the negative search")
        var clock=0L
        assertFailsWith<IllegalStateException>{
            SnapshotSelectors.matchRuleWithClock(listOf(skip),emptyList(),listOf(missing),emptyList(),input,10000,1) { clock++ }
        }
        // Also exercise the real-clock public API; a nanosecond budget must fail closed.
        assertFailsWith<IllegalStateException>{SnapshotSelectors.matchRule(listOf(skip),emptyList(),listOf(missing),emptyList(),input,10000,1)}
    }
}
