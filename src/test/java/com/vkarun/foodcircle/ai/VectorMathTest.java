package com.vkarun.foodcircle.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

// Plain unit tests: no Spring, no database, no Ollama.
class VectorMathTest {

    @Test
    void normalise_threeFour_becomesPointSixPointEight() {
        float[] result = VectorMath.normalise(new float[]{3f, 4f});

        assertThat(result[0]).isCloseTo(0.6f, within(1e-6f));
        assertThat(result[1]).isCloseTo(0.8f, within(1e-6f));
    }

    @Test
    void normalise_alwaysGivesLengthOne() {
        float[] result = VectorMath.normalise(new float[]{2f, -7f, 0.5f, 10f});

        double sumOfSquares = 0;
        for (float x : result) {
            sumOfSquares += x * x;
        }
        assertThat(Math.sqrt(sumOfSquares)).isCloseTo(1.0, within(1e-6));
    }

    @Test
    void normalise_aVectorThatAlreadyHasLengthOne_staysTheSame() {
        float[] result = VectorMath.normalise(new float[]{0.6f, 0.8f});

        assertThat(result[0]).isCloseTo(0.6f, within(1e-6f));
        assertThat(result[1]).isCloseTo(0.8f, within(1e-6f));
    }

    @Test
    void normalise_doesNotChangeTheInput() {
        float[] input = {3f, 4f};

        VectorMath.normalise(input);

        assertThat(input).containsExactly(3f, 4f);
    }

    @Test
    void normalise_allZeros_isRejected() {
        assertThatThrownBy(() -> VectorMath.normalise(new float[]{0f, 0f, 0f}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("length 0");
    }
}
