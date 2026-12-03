package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.repository.PlaceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

// BranchFinder against the real test database. The user stands at (17.40, 78.40); places are put north of them,
// 0.01 degree of latitude ~ 1.1 km, so which branch is nearest is known in advance.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(BranchFinder.class)
class BranchFinderTest {

    private static final double USER_LAT = 17.40;
    private static final double USER_LNG = 78.40;

    @Autowired
    private BranchFinder branchFinder;

    @Autowired
    private PlaceRepository placeRepository;

    private long nextOsmId = 1;

    private Place place(String name, double latitude) {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, name, PlaceCategory.RESTAURANT, null, latitude, USER_LNG, null));
    }

    @Test
    void exactName_returnsEveryBranchWithThatName_nearestFirst() {
        Place far = place("Paradise", 17.45);         // ~5.6 km
        Place near = place("PARADISE", 17.41);        // ~1.1 km
        place("Paradise Biryani", 17.401);            // nearer still, but a different name: not a branch

        BranchFinder.Result result = branchFinder.find("paradise", USER_LAT, USER_LNG);

        assertThat(result.step()).isEqualTo(BranchFinder.MatchStep.EXACT);
        assertThat(result.branches()).extracting(b -> b.place().getId()).containsExactly(near.getId(), far.getId());
        assertThat(result.branches().get(0).distanceKm()).isCloseTo(1.11, within(0.01));
    }

    @Test
    void noExactName_fallsBackToContains_andReturnsTheNearestMatchsChain() {
        Place near = place("Cafe Coffee Day", 17.41);
        Place far = place("Cafe Coffee Day", 17.45);
        place("Coffee Day Express", 17.49);           // also contains "coffee day", but farther: another business

        BranchFinder.Result result = branchFinder.find("coffee day", USER_LAT, USER_LNG);

        assertThat(result.step()).isEqualTo(BranchFinder.MatchStep.CONTAINS);
        assertThat(result.branches()).extracting(b -> b.place().getId()).containsExactly(near.getId(), far.getId());
    }

    @Test
    void containsFallback_whenTheNearestMatchIsAnotherBusiness_returnsOnlyThatBusinessesBranches() {
        place("Cafe Coffee Day", 17.45);
        Place express = place("Coffee Day Express", 17.41);   // nearest match: its chain is what we report

        BranchFinder.Result result = branchFinder.find("coffee day", USER_LAT, USER_LNG);

        assertThat(result.step()).isEqualTo(BranchFinder.MatchStep.CONTAINS);
        assertThat(result.branches()).extracting(b -> b.place().getId()).containsExactly(express.getId());
    }

    @Test
    void noMatchAtAll_returnsNone() {
        place("Paradise", 17.41);

        BranchFinder.Result result = branchFinder.find("Bawarchi", USER_LAT, USER_LNG);

        assertThat(result.step()).isEqualTo(BranchFinder.MatchStep.NONE);
        assertThat(result.branches()).isEmpty();
    }

    @Test
    void closedBranches_areLeftOut() {
        Place closed = place("Paradise", 17.401);
        closed.markClosed();
        placeRepository.save(closed);
        Place open = place("Paradise", 17.45);

        BranchFinder.Result result = branchFinder.find("Paradise", USER_LAT, USER_LNG);

        assertThat(result.branches()).extracting(b -> b.place().getId()).containsExactly(open.getId());
    }

    @Test
    void likeWildcardsInTheName_areMatchedAsPlainText() {
        place("Paradise", 17.41);

        // Unescaped, "%" would match every place in the contains step.
        assertThat(branchFinder.find("%", USER_LAT, USER_LNG).step()).isEqualTo(BranchFinder.MatchStep.NONE);
    }

    @Test
    void blankName_returnsNoneWithoutQuerying() {
        assertThat(branchFinder.find("  ", USER_LAT, USER_LNG).step()).isEqualTo(BranchFinder.MatchStep.NONE);
        assertThat(branchFinder.find(null, USER_LAT, USER_LNG).step()).isEqualTo(BranchFinder.MatchStep.NONE);
    }
}
