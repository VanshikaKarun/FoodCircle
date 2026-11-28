package com.vkarun.foodcircle.service;

import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewDish;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// Builds the text that becomes a review's vector (user decision 2026-11-29: review text plus dishes):
//   Lovely quiet place, great filter coffee.
//   Dishes: Filter coffee (liked), Masala tea (disliked), Banana bread.
// Plain Java, no Spring and no database, so it is unit-tested on its own.
// Changing this format means every stored vector must be rebuilt (the model column does not notice).
public final class EmbeddingText {

    private EmbeddingText() {
    }

    // Empty when there is nothing to embed (no text and no dishes): the backfill skips such a review.
    public static Optional<String> of(Review review) {
        String text = review.getText() == null ? "" : review.getText().strip();
        String dishLine = dishLine(review.getDishes());

        if (text.isEmpty() && dishLine.isEmpty()) {
            return Optional.empty();
        }
        if (dishLine.isEmpty()) {
            return Optional.of(text);
        }
        if (text.isEmpty()) {
            return Optional.of(dishLine);
        }
        return Optional.of(text + "\n" + dishLine);
    }

    // "Dishes: A (liked), B (disliked), C." or "" when there are none.
    private static String dishLine(List<ReviewDish> dishes) {
        if (dishes.isEmpty()) {
            return "";
        }
        // Sorted by id = the order they were entered. The list itself has no fixed order (no @OrderBy), and the same
        // review must always give the same text, so the same vector. Unsaved dishes (no id yet) keep their list order.
        List<String> parts = dishes.stream()
                .sorted(Comparator.comparing(ReviewDish::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(EmbeddingText::describe)
                .toList();
        return "Dishes: " + String.join(", ", parts) + ".";
    }

    private static String describe(ReviewDish dish) {
        if (dish.getLiked() == null) {
            return dish.getDishName();
        }
        return dish.getDishName() + (dish.getLiked() ? " (liked)" : " (disliked)");
    }
}
