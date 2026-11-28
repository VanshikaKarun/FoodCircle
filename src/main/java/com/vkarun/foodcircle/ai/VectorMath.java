package com.vkarun.foodcircle.ai;

// Small maths on embedding vectors. Plain Java: no Spring, no database (like geo/Haversine).
public final class VectorMath {

    private VectorMath() {
    }

    // Returns a NEW vector pointing the same way with length exactly 1 (decision 2026-11-28: normalise on store),
    // so the search can compare vectors with the plain dot product. The input array is not changed.
    // Example: (3, 4) has length 5 -> (0.6, 0.8).
    public static float[] normalise(float[] vector) {
        double sumOfSquares = 0;
        for (float x : vector) {
            sumOfSquares += x * x;
        }
        double length = Math.sqrt(sumOfSquares);

        // An all-zero vector has no direction, so it cannot be normalised (and would mean the model returned nothing useful).
        if (length == 0) {
            throw new IllegalArgumentException("Cannot normalise a vector of length 0");
        }

        float[] result = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            result[i] = (float) (vector[i] / length);
        }
        return result;
    }
}
