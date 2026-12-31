package com.freeview.tv.proprietary;

import java.util.ArrayList;
import java.util.List;

public final class OriginalHevc4364R68Test {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    static void vector(OriginalHevcInterSyntax.Motion motion, int x, int y) {
        check(motion != null && motion.index == 0 && motion.x == x && motion.y == y,
                "unexpected temporal motion");
    }
    static void reject(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("invalid motion accepted");
    }

    public static void main(String[] args) throws Exception {
        var col = new OriginalHevcTemporalMerge.Collocated(8, 4, 16, -8);
        vector(OriginalHevcTemporalMerge.project(12, 8, col), 16, -8);
        vector(OriginalHevcTemporalMerge.project(12, 10, col), 8, -4);
        vector(OriginalHevcTemporalMerge.project(12, 4, col), 32, -16);
        vector(OriginalHevcTemporalMerge.project(12, 16, col), -16, 8);
        vector(OriginalHevcTemporalMerge.project(1000, 0,
                new OriginalHevcTemporalMerge.Collocated(1, 0, 32767, -32768)), 32767, -32768);
        vector(OriginalHevcTemporalMerge.project(Integer.MAX_VALUE, Integer.MIN_VALUE,
                new OriginalHevcTemporalMerge.Collocated(Integer.MAX_VALUE, Integer.MIN_VALUE, -32768, 32767)), -32768, 32767);
        reject(() -> new OriginalHevcTemporalMerge.Collocated(8, 8, 0, 0));
        reject(() -> OriginalHevcTemporalMerge.project(5, 5, col));
        reject(() -> new OriginalHevcTemporalMerge.Collocated(8, 4, 32768, 0));
        check(OriginalHevcTemporalMerge.p(8, 4, null) == null, "unavailable P");
        check(OriginalHevcTemporalMerge.b(8, 4, 12, null, null) == null, "unavailable B");

        int count = 0;
        for (int x = -128; x <= 128; x++) {
            var c = new OriginalHevcTemporalMerge.Collocated(8, 4, x, -x);
            // Exact power-of-two distances; half-unit ties round toward zero.
            int half = x / 2;
            vector(OriginalHevcTemporalMerge.project(12, 10, c), half, -half);
            vector(OriginalHevcTemporalMerge.project(12, 4, c), x * 2, -x * 2);
            vector(OriginalHevcTemporalMerge.project(12, 16, c), -x, x);
            count += 3;
        }
        var first = OriginalHevc4364R65Test.p(4);
        var temporal = OriginalHevcTemporalMerge.p(12, 10, col);
        var bi = OriginalHevcTemporalMerge.b(12, 10, 14, col, col);
        vector(bi.l0, 8, -4);
        vector(bi.l1, -8, 4);
        for (int max = 1; max <= 5; max++) {
            var candidates = OriginalHevcSpatialMerge.pWithTemporal(max, 1, temporal, first, null, null, null, null);
            check(candidates.size() == max && candidates.get(0) == first, "P spatial order");
            if (max > 1) check(candidates.get(1) == temporal, "P temporal order");
            var both = OriginalHevcSpatialMerge.bWithTemporal(max, new int[]{10}, new int[]{14},
                    bi, first, null, null, null, null);
            check(both.size() == max && both.get(0) == first, "B spatial order");
            if (max > 1) {
                check(both.get(1) == bi, "B temporal order");
                check(OriginalHevcSpatialMerge.decodeBWithTemporal(max, new int[]{10}, new int[]{14},
                        OriginalHevc4364R65Test.bins(1), bi, first, null, null, null, null) == bi, "B selection");
            }
            count++;
        }
        reject(() -> OriginalHevcSpatialMerge.pWithTemporal(5, 1, bi, null, null, null, null, null));
        var wrong = OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(1, 0, 0), null);
        reject(() -> OriginalHevcSpatialMerge.pWithTemporal(5, 2, wrong, null, null, null, null, null));

        // Exercise selected temporal prediction through the existing parsed-block reconstruction.
        var empty = OriginalHevc4364R56Test.r("11");
        var prev = OriginalHevc4364R56Test.r(OriginalHevc4364R60Test.ue(1)
                + OriginalHevc4364R60Test.ue(0) + OriginalHevc4364R60Test.ue(0) + "1");
        for (int depth : new int[]{8, 10}) for (int value = 0; value < 64; value++) {
            var sequence = new OriginalHevcInterSequence(4, 4, depth, 4, 0, 192);
            sequence.intra(0, empty, true, false, OriginalHevc4364R56Test.picture(value));
            var chosen = OriginalHevcSpatialMerge.decodePWithTemporal(5, 1,
                    OriginalHevc4364R65Test.bins(0), temporal, null, null, null, null, null);
            var blocks = new ArrayList<OriginalHevcInterSequence.Block>();
            for (int plane = 0; plane < 3; plane++) {
                int n = plane == 0 ? 4 : 2;
                blocks.add(chosen.block(plane, 0, 0, n, n, null, null));
            }
            var frames = sequence.inter(1, prev, false, true, 1, null, 0, null, blocks);
            OriginalHevc4364R60Test.pixels(frames.get(0), 1, value);
            count++;
        }
        System.out.println("PASS R68: " + count + " temporal motion scaling, list order and reconstruction cases");
    }
}
