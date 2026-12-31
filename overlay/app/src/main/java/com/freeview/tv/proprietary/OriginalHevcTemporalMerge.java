package com.freeview.tv.proprietary;

/**
 * Short-term temporal motion projection and merge-candidate construction.
 *
 * This implements the signed motion scaling operation described in ITU-T H.265
 * (2024), clause 8.5.3.2.9. Position availability, collocated list selection and
 * long-term reference identification remain the caller's responsibility.
 * Nothing here claims to parse compressed inter-picture slices.
 */
public final class OriginalHevcTemporalMerge {
    private OriginalHevcTemporalMerge() {}

    public record Collocated(int picturePoc, int referencePoc, int x, int y) {
        public Collocated {
            if (picturePoc == referencePoc || x < -32768 || x > 32767
                    || y < -32768 || y > 32767) {
                throw new IllegalArgumentException("invalid short-term collocated motion");
            }
        }
    }

    private static int clamp(long value, int min, int max) {
        return (int) Math.max(min, Math.min(max, value));
    }

    private static int scaledComponent(int factor, int component) {
        long product = (long) factor * component;
        long rounded = (Math.abs(product) + 127) / 256;
        return clamp(product < 0 ? -rounded : rounded, -32768, 32767);
    }

    /**
     * The output references position zero in the current active reference list.
     * A null collocated vector means the temporal candidate is unavailable.
     */
    public static OriginalHevcInterSyntax.Motion project(int currentPoc, int targetPoc,
            Collocated collocated) {
        if (collocated == null) return null;
        long currentDistance = (long) currentPoc - targetPoc;
        long collocatedDistance = (long) collocated.picturePoc() - collocated.referencePoc();
        if (currentDistance == 0) {
            throw new IllegalArgumentException("current short-term reference must be distinct");
        }
        if (currentDistance == collocatedDistance) {
            return OriginalHevcInterSyntax.candidate(0, collocated.x(), collocated.y());
        }
        int source = clamp(collocatedDistance, -128, 127);
        int target = clamp(currentDistance, -128, 127);
        int reciprocal = (16384 + Math.abs(source) / 2) / source;
        int factor = clamp(((long) target * reciprocal + 32) >> 6, -4096, 4095);
        return OriginalHevcInterSyntax.candidate(0, scaledComponent(factor, collocated.x()),
                scaledComponent(factor, collocated.y()));
    }

    /** Construct one optional temporal candidate from caller-selected collocated vectors. */
    public static OriginalHevcInterSyntax.Prediction p(int currentPoc, int referencePoc, Collocated l0) {
        var prediction = project(currentPoc, referencePoc, l0);
        return prediction == null ? null : OriginalHevcInterSyntax.candidate(prediction, null);
    }

    public static OriginalHevcInterSyntax.Prediction b(int currentPoc, int referencePoc0, int referencePoc1,
            Collocated l0, Collocated l1) {
        var first = project(currentPoc, referencePoc0, l0);
        var second = project(currentPoc, referencePoc1, l1);
        return first == null && second == null ? null : OriginalHevcInterSyntax.candidate(first, second);
    }
}
