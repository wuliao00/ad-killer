package io.github.adkiller.core;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

/** The cheap contrast/edge/aspect gate may skip only work whose result is semantically false. */
public class RoiTemplatePrefilterTest {
    private static final class Flat implements RoiTemplate.Pixels {
        private final int value;
        Flat(int value) { this.value = value; }
        public int width() { return 32; }
        public int height() { return 32; }
        public int argb(int x, int y) { return 0xff000000 | value * 0x010101; }
    }
    private static RoiTemplate.Budget budget() { return new RoiTemplate.Budget(1000000, 150000000L, () -> 0L); }
    private static final RoiTemplate.Roi ROI = new RoiTemplate.Roi(0, 0, 32, 32);

    @Test public void impossibleCandidateStillProducesAScoreButNeverSimilar() {
        RoiTemplate flat = RoiTemplate.capture(new Flat(128), ROI, budget());
        RoiTemplate.Result result = flat.compare(new Flat(128), Collections.singletonList(ROI), budget());
        assertEquals(RoiTemplate.Status.COMPLETE, result.status);
        assertEquals(0, result.similarCount);
        assertEquals(1, result.scores.size());
        // -1 is the documented sentinel: the descriptor was not computed because the gate already failed.
        assertEquals(-1, result.scores.get(0).hashDistance);
        assertFalse(result.scores.get(0).similar);
    }

    private static final class Pattern implements RoiTemplate.Pixels {
        public int width() { return 32; }
        public int height() { return 32; }
        public int argb(int x, int y) { int v = (x * 47 + y * 89 + x * y * 13) & 255; return 0xff000000 | v * 0x010101; }
    }

    @Test public void candidateThatPassesTheGateStillComputesDistanceAndMatch() {
        RoiTemplate reference = RoiTemplate.capture(new Pattern(), ROI, budget());
        RoiTemplate.Result same = reference.compare(new Pattern(), Collections.singletonList(ROI), budget());
        assertEquals(1, same.similarCount);
        assertEquals(0, same.scores.get(0).hashDistance);
        assertEquals(0, same.scores.get(0).meanError, 0);

        RoiTemplate.Result empty = reference.compare(new Pattern(), Collections.emptyList(), budget());
        assertEquals(RoiTemplate.Status.COMPLETE, empty.status);
        assertEquals(0, empty.scores.size());
    }
}
