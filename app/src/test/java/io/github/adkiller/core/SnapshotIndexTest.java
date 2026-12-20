package io.github.adkiller.core;

import io.github.adkiller.selector.SnapshotSelectors;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

/** The per-GkdTree SnapshotIndex memoizes validation only; every selector result must be identical. */
public class SnapshotIndexTest {
    private static SnapshotSelectors.Node node(int parent, String text) {
        Map<String,Object> a = new LinkedHashMap<>();
        for (String k : Arrays.asList("id", "vid", "desc")) a.put(k, null);
        a.put("name", "android.widget.Button");
        a.put("text", text);
        for (String k : Arrays.asList("clickable", "focusable", "checkable", "checked", "editable", "longClickable", "visibleToUser")) a.put(k, false);
        for (String k : Arrays.asList("left", "top", "right", "bottom", "width", "height")) a.put(k, 0);
        return new SnapshotSelectors.Node(parent, a);
    }

    @Test public void cachedIndexMatchesExistingApis() {
        List<SnapshotSelectors.Node> tree = Arrays.asList(node(-1, "root"), node(0, "跳过广告"), node(0, "确定"));
        SnapshotSelectors.SnapshotIndex index = SnapshotSelectors.SnapshotIndex.of(tree);
        assertArrayEquals(SnapshotSelectors.find("[text='跳过广告']", tree, 10000, 10000000L),
                SnapshotSelectors.findCached("[text='跳过广告']", index, 10000, 10000000L));
        assertArrayEquals(SnapshotSelectors.findComplete("[text='确定']", tree, 10000, 10000000L),
                SnapshotSelectors.findCompleteCached("[text='确定']", index, 10000, 10000000L));
        List<String> pos = Collections.singletonList("[text='跳过广告']");
        List<String> none = Collections.emptyList();
        assertEquals(SnapshotSelectors.matchRule(pos, none, none, none, tree, 10000, 10000000L),
                SnapshotSelectors.matchRuleCached(pos, none, none, none, index, 10000, 10000000L));
        // The same index must be safe to reuse for different rules and repeated evaluations.
        assertEquals(1, SnapshotSelectors.matchRuleCached(pos, none, none, none, index, 10000, 10000000L));
        assertEquals(-1, SnapshotSelectors.matchRuleCached(Collections.singletonList("[text='取消']"), none, none, none, index, 10000, 10000000L));
        assertEquals(1, SnapshotSelectors.matchRuleCached(pos, none, none, none, index, 10000, 10000000L));
    }

    @Test public void cachedFindKeepsExhaustionSemantics() {
        List<SnapshotSelectors.Node> tree = Arrays.asList(node(-1, "root"), node(0, "跳过广告"));
        SnapshotSelectors.SnapshotIndex index = SnapshotSelectors.SnapshotIndex.of(tree);
        assertArrayEquals(new int[0], SnapshotSelectors.findCached("[text='跳过广告']", index, 1, 10000000L));
        try {
            SnapshotSelectors.findCompleteCached("[text='跳过广告']", index, 1, 10000000L);
            fail("findCompleteCached must propagate an incomplete evaluation");
        } catch (IllegalStateException expected) { /* Limit */ }
    }
}
