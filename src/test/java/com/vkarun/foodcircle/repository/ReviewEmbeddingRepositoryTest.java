package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewEmbedding;
import com.vkarun.foodcircle.entity.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

// review_embeddings against the real PostgreSQL test database (D41 storage decisions, 2026-11-28).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class ReviewEmbeddingRepositoryTest {

    @Autowired
    private ReviewEmbeddingRepository embeddingRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User asha;
    private Place place;

    @BeforeEach
    void setUp() {
        asha = userRepository.save(new User("asha", "Asha", "not-a-real-hash"));
        place = placeRepository.save(new Place(OsmType.NODE, 1L, "Cafe One", PlaceCategory.CAFE, null, 17.4, 78.4, null));
    }

    private Review review(String text) {
        return reviewRepository.save(new Review(asha, place, 4, 4, text));
    }

    // A 768-number vector (the column only accepts exactly 768) whose first numbers we choose; the rest are 0.
    private static float[] vector768(float... first) {
        float[] vector = new float[768];
        System.arraycopy(first, 0, vector, 0, first.length);
        return vector;
    }

    // Proves the column is pgvector's vector type with 768 dimensions (hibernate-vector, @Array(length = 768)).
    // format_type gives the full type name including the size, e.g. "vector(768)".
    @Test
    void embeddingColumn_isAVectorOf768() {
        String type = jdbcTemplate.queryForObject("""
                select format_type(atttypid, atttypmod) from pg_attribute
                where attrelid = 'review_embeddings'::regclass and attname = 'embedding'""", String.class);

        assertThat(type).isEqualTo("vector(768)");
    }

    // PostgreSQL itself refuses a vector of the wrong size (a new guarantee real[] did not give).
    @Test
    void vectorOfTheWrongSize_isRejectedByTheDatabase() {
        Review review = review("quiet cafe");

        assertThatThrownBy(() -> embeddingRepository.saveAndFlush(new ReviewEmbedding(review, "test-model", new float[]{1f})))
                .hasMessageContaining("expected 768 dimensions");
    }

    @Test
    void savedVector_comesBackWithExactlyTheSameNumbers() {
        Review review = review("quiet cafe");
        float[] vector = vector768(0.6f, -0.8f, 0.0123f);
        embeddingRepository.save(new ReviewEmbedding(review, "test-model", vector));

        entityManager.flush();   // write to the database now
        entityManager.clear();   // forget the cached object, so the next read really comes from the database

        ReviewEmbedding loaded = embeddingRepository.findById(review.getId()).orElseThrow();
        assertThat(loaded.getEmbedding()).containsExactly(vector);   // all 768 numbers, in order
        assertThat(loaded.getModel()).isEqualTo("test-model");
        assertThat(loaded.getReviewId()).isEqualTo(review.getId());   // the key is the review's own id
    }

    @Test
    void deletingTheReview_deletesItsVector() {
        Review review = review("quiet cafe");
        embeddingRepository.saveAndFlush(new ReviewEmbedding(review, "test-model", vector768(1f)));

        // Plain SQL on purpose: this tests the database's own ON DELETE CASCADE, not Hibernate.
        jdbcTemplate.update("delete from reviews where id = ?", review.getId());

        Integer left = jdbcTemplate.queryForObject(
                "select count(*) from review_embeddings where review_id = ?", Integer.class, review.getId());
        assertThat(left).isZero();
    }

    @Test
    void findReviewsWithoutEmbedding_returnsOnlyReviewsThatHaveNoVector_oldestIdFirst() {
        Review embedded = review("has a vector");
        Review first = review("no vector yet");
        Review second = review("no vector either");
        embeddingRepository.saveAndFlush(new ReviewEmbedding(embedded, "test-model", vector768(1f)));

        assertThat(embeddingRepository.findReviewsWithoutEmbedding(0L, Limit.of(10)))
                .extracting(Review::getId)
                .containsExactly(first.getId(), second.getId());

        assertThat(embeddingRepository.findReviewsWithoutEmbedding(0L, Limit.of(1)))   // batches respect the limit
                .extracting(Review::getId)
                .containsExactly(first.getId());
    }

    // Semantic search query: closest first, distance = cosine distance, limit respected, other models ignored.
    @Test
    void findClosest_returnsTheNearestVectorsFirst_withTheirDistance() {
        Review same = review("same direction");
        Review near = review("a little off");
        Review opposite = review("opposite");
        Review otherModel = review("other model");
        embeddingRepository.save(new ReviewEmbedding(same, "test-model", vector768(1f, 0f)));
        embeddingRepository.save(new ReviewEmbedding(near, "test-model", vector768(0.8f, 0.6f)));
        embeddingRepository.save(new ReviewEmbedding(opposite, "test-model", vector768(-1f, 0f)));
        embeddingRepository.save(new ReviewEmbedding(otherModel, "other-model", vector768(1f, 0f)));
        entityManager.flush();

        List<ReviewEmbeddingRepository.Neighbour> hits = embeddingRepository.findClosest(vector768(1f, 0f), "test-model", 10);

        assertThat(hits).extracting(ReviewEmbeddingRepository.Neighbour::getReviewId)
                .containsExactly(same.getId(), near.getId(), opposite.getId());
        // 1 - cosine: 1-1, 1-0.8, 1-(-1). Close to, not exactly: 0.8 and 0.6 are stored as float (real), not exact decimals.
        assertThat(hits.get(0).getDistance()).isCloseTo(0.0, within(1e-6));
        assertThat(hits.get(1).getDistance()).isCloseTo(0.2, within(1e-6));
        assertThat(hits.get(2).getDistance()).isCloseTo(2.0, within(1e-6));
        assertThat(embeddingRepository.findClosest(vector768(1f, 0f), "test-model", 2)).hasSize(2);
    }

    // The next batch starts after the last id handled, so a review skipped in one batch is not fetched again.
    @Test
    void findReviewsWithoutEmbedding_startsAfterTheGivenId() {
        Review first = review("no vector yet");
        Review second = review("no vector either");

        assertThat(embeddingRepository.findReviewsWithoutEmbedding(first.getId(), Limit.of(10)))
                .extracting(Review::getId)
                .containsExactly(second.getId());
    }
}
