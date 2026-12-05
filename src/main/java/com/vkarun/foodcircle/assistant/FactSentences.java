package com.vkarun.foodcircle.assistant;

import java.util.ArrayList;
import java.util.List;

// Option 3 (user decision 2026-12-06): Java writes every sentence that holds a number (distance, rating, counts),
// so the answer's numbers are always exactly the facts. The model only adds a short summary of the review texts.
// Plain Java, no Spring, no model: unit-tested in FactSentencesTest.
final class FactSentences {

    private FactSentences() {
    }

    static String write(PlaceFacts facts) {
        PlaceFacts.Branch nearest = facts.nearestBranch();
        String name = nearest.name();
        String topic = facts.lookingFor();
        List<String> sentences = new ArrayList<>();

        switch (facts.topicResult()) {
            case AT_NEAREST -> {
                sentences.add("The nearest " + name + " is " + distance(nearest) + ", " + rating(nearest) + ".");
                addChain(sentences, facts.chain(), name);
                addTopic(sentences, nearest, topic);
            }
            case AT_OTHER_BRANCH -> {
                PlaceFacts.Branch other = facts.topicBranch();
                sentences.add("The nearest " + name + " is " + distance(nearest) + ", " + rating(nearest)
                        + ", but none of its reviews mention " + topic + ".");
                addChain(sentences, facts.chain(), name);
                sentences.add("Another " + name + " branch" + address(other) + " is " + distance(other) + ", "
                        + rating(other) + ".");
                addTopic(sentences, other, topic);
            }
            case NOT_FOUND -> {
                sentences.add("No review of any " + name + " branch mentions " + topic + ".");
                sentences.add("The nearest " + name + " is " + distance(nearest) + ", " + rating(nearest) + ".");
                addChain(sentences, facts.chain(), name);
            }
        }
        return String.join(" ", sentences);
    }

    // "about 1.6 km away in a straight line": distances are haversine, never road distance (D41).
    private static String distance(PlaceFacts.Branch branch) {
        return "about " + branch.distanceKm() + " km away in a straight line";
    }

    // "rated 3.7 out of 5 from 28 reviews", or "with no reviews yet".
    private static String rating(PlaceFacts.Branch branch) {
        if (branch.reviewCount() == 0) {
            return "with no reviews yet";
        }
        return "rated " + branch.rating() + " out of 5 from " + count(branch.reviewCount(), "review");
    }

    // " (Road No. 1)" when the place has an address, else nothing (most OSM places have none, D23).
    private static String address(PlaceFacts.Branch branch) {
        return branch.address() == null ? "" : " (" + branch.address() + ")";
    }

    // Only for chains: "There are 8 open Paradise branches, rated 3.6 out of 5 on average over 78 reviews."
    private static void addChain(List<String> sentences, PlaceFacts.Chain chain, String name) {
        if (chain.openBranches() <= 1) {
            return;
        }
        String start = "There are " + chain.openBranches() + " open " + name + " branches";
        if (chain.rating() == null) {
            sentences.add(start + ", none with reviews yet.");
        } else {
            sentences.add(start + ", rated " + chain.rating() + " out of 5 on average over "
                    + count(chain.reviewCount(), "review") + ".");
        }
    }

    // "24 reviews mention biryani." and "Chicken biryani was liked 19 times and disliked 0 times; ...".
    // Either part may be missing: a dish row alone, or review texts alone, both count as "topic found".
    private static void addTopic(List<String> sentences, PlaceFacts.Branch branch, String topic) {
        if (branch.topicReviewCount() > 0) {
            String verb = branch.topicReviewCount() == 1 ? " mentions " : " mention ";
            sentences.add(count(branch.topicReviewCount(), "review") + verb + topic + ".");
        }
        List<String> dishes = new ArrayList<>();
        for (PlaceFacts.DishCount dish : branch.topicDishes()) {
            dishes.add(dish.dish() + " was liked " + count(dish.liked(), "time")
                    + " and disliked " + count(dish.disliked(), "time"));
        }
        if (!dishes.isEmpty()) {
            sentences.add(String.join("; ", dishes) + ".");
        }
    }

    // 1 -> "1 review", 28 -> "28 reviews".
    private static String count(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }
}
