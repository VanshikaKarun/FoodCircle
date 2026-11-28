package com.vkarun.foodcircle.service;

import com.vkarun.foodcircle.entity.Review;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// Plain unit tests: the reviews are never saved, so no database is needed.
class EmbeddingTextTest {

    private static Review review(String text) {
        return new Review(null, null, 4, 4, text);
    }

    @Test
    void textAndDishes_giveTheTextThenOneDishLine() {
        Review review = review("Lovely quiet place, great filter coffee.");
        review.addDish("Filter coffee", true);
        review.addDish("Masala tea", false);
        review.addDish("Banana bread", null);

        assertThat(EmbeddingText.of(review)).contains(
                "Lovely quiet place, great filter coffee.\nDishes: Filter coffee (liked), Masala tea (disliked), Banana bread.");
    }

    @Test
    void textOnly_givesJustTheText() {
        assertThat(EmbeddingText.of(review("Cozy and calm."))).contains("Cozy and calm.");
    }

    @Test
    void dishesOnly_givesJustTheDishLine() {
        Review review = review(null);
        review.addDish("Biryani", true);

        assertThat(EmbeddingText.of(review)).contains("Dishes: Biryani (liked).");
    }

    @Test
    void noTextAndNoDishes_givesNothingToEmbed() {
        assertThat(EmbeddingText.of(review(null))).isEmpty();
        assertThat(EmbeddingText.of(review("   "))).isEmpty();   // only spaces counts as no text
    }

    @Test
    void spacesAroundTheText_areRemoved() {
        assertThat(EmbeddingText.of(review("  Great dosa.  "))).contains("Great dosa.");
    }
}
