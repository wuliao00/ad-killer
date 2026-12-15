// GPL-3.0: derived from pinned GKD upstream. See selector/NOTICE.md for fixture adaptations.
package li.gkd.selector

// Equivalent to the pinned upstream JSON5 fixture; expressed as objects to avoid test-only serialization plugins.
internal fun testTree(): TestNode = TestNode("root", "Root", mapOf("id" to "root"), listOf(
    TestNode("header", "android.widget.LinearLayout", mapOf("vid" to "header"), listOf(
        TestNode("title", "android.widget.TextView", mapOf("text" to "Title", "width" to 100, "clickable" to false)),
        TestNode("confirm", "android.widget.Button", mapOf("text" to "Confirm", "width" to 120, "clickable" to true)),
        TestNode("cancel", "android.widget.Button", mapOf("text" to "Cancel", "width" to 80, "clickable" to true))
    )),
    TestNode("content", "android.widget.FrameLayout", mapOf("vid" to "content"), listOf(
        TestNode("card1", "Card", children = listOf(
            TestNode("alpha", "android.widget.TextView", mapOf("text" to "Alpha42")),
            TestNode("logo", "android.widget.ImageView", mapOf("desc" to "logo"))
        )),
        TestNode("card2", "Card", children = listOf(
            TestNode("beta", "android.widget.TextView", mapOf("text" to "Beta7")),
            TestNode("open", "android.widget.Button", mapOf("text" to "Open", "clickable" to true))
        ))
    )),
    TestNode("footer", "Footer", mapOf("text" to "Done"))
))

internal fun compileSelector(source: String): Selector = Selector.compile(source).value
