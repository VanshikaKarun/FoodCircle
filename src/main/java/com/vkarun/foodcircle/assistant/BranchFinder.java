package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.geo.Haversine;
import com.vkarun.foodcircle.repository.PlaceRepository;
import com.vkarun.foodcircle.service.PlaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

// Assistant PLACE path, step 1 (decisions ii and vi, 2026-12-03): the place name from call 1 -> the open branches of
// that chain, nearest to the user first. Tries the strictest match first and only loosens it when nothing was found:
//   1. EXACT:    the name equals a place name, ignoring case ("paradise" -> the 8 "Paradise" places)
//   2. CONTAINS: a place name contains the text ("coffee day" -> "Cafe Coffee Day"); then the nearest match is taken
//                and its branches are the places with exactly that name, so unrelated "... Paradise" places stay out
//   (3. FUZZY with pg_trgm comes here once the extension is installed)
// Plain database reads and arithmetic: no model call, so nothing here waits on Ollama.
@Component
public class BranchFinder {

    private static final Logger log = LoggerFactory.getLogger(BranchFinder.class);

    // A contains-match can hit many places; we only need enough to find the nearest. In Hyderabad the widest real
    // case, "paradise", gives 24. The query sorts by name, so with more than 50 matches the nearest could be missed.
    static final int MAX_CONTAINS_MATCHES = 50;

    private final PlaceRepository placeRepository;

    public BranchFinder(PlaceRepository placeRepository) {
        this.placeRepository = placeRepository;
    }

    // Which matching step found the branches. Kept for the test log: "which name step matched".
    public enum MatchStep {
        EXACT,
        CONTAINS,
        NONE
    }

    // One branch and its straight-line (haversine) distance from the user, not rounded yet.
    public record Branch(Place place, double distanceKm) {
    }

    // branches: nearest first; empty when step is NONE.
    public record Result(MatchStep step, List<Branch> branches) {
    }

    public Result find(String name, double latitude, double longitude) {
        if (name == null || name.isBlank()) {
            return new Result(MatchStep.NONE, List.of());
        }
        String text = name.strip();

        List<Place> exact = placeRepository.findOpenByExactNameIgnoreCase(text);
        if (!exact.isEmpty()) {
            return result(MatchStep.EXACT, text, exact, latitude, longitude);
        }

        List<Place> contains = placeRepository.findOpenByNamePattern(
                PlaceService.likePattern(text), Limit.of(MAX_CONTAINS_MATCHES));
        if (!contains.isEmpty()) {
            // The matches may be different businesses ("Hotel Paradise", "Bamboo Paradise"): take the nearest one,
            // then its chain = every open place with exactly its name (this includes the nearest place itself).
            Place nearest = sortedByDistance(contains, latitude, longitude).get(0).place();
            List<Place> chain = placeRepository.findOpenByExactNameIgnoreCase(nearest.getName());
            return result(MatchStep.CONTAINS, text, chain, latitude, longitude);
        }

        log.debug("branch search \"{}\" -> no match", text);
        return new Result(MatchStep.NONE, List.of());
    }

    private static Result result(MatchStep step, String text, List<Place> places, double latitude, double longitude) {
        List<Branch> branches = sortedByDistance(places, latitude, longitude);
        // The user's coordinates are left out of the log on purpose (location is personal data).
        log.debug("branch search \"{}\" -> {} match, {} branches named \"{}\"",
                text, step, branches.size(), branches.get(0).place().getName());
        return new Result(step, branches);
    }

    // Nearest first; equal distances (same coordinates) are ordered by id, so the result is always the same.
    private static List<Branch> sortedByDistance(List<Place> places, double latitude, double longitude) {
        return places.stream()
                .map(p -> new Branch(p, Haversine.distanceKm(latitude, longitude, p.getLatitude(), p.getLongitude())))
                .sorted(Comparator.comparingDouble(Branch::distanceKm).thenComparing(b -> b.place().getId()))
                .toList();
    }
}
