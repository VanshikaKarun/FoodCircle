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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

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

    // Proves what Hibernate 7.4.5 makes of a plain float[] field: a PostgreSQL array of 4-byte floats (real[]).
    @Test
    void embeddingColumn_isAnArrayOfRealNumbers() {
        Map<String, Object> column = jdbcTemplate.queryForMap("""
                select data_type, udt_name from information_schema.columns
                where table_name = 'review_embeddings' and column_name = 'embedding'""");

        assertThat(column.get("data_type")).isEqualTo("ARRAY");
        assertThat(column.get("udt_name")).isEqualTo("_float4");   // PostgreSQL's internal name for real[]
    }

    @Test
    void savedVector_comesBackWithExactlyTheSameNumbers() {
        Review review = review("quiet cafe");
        float[] vector = {0.6f, -0.8f, 0.0123f};
        embeddingRepository.save(new ReviewEmbedding(review, "test-model", vector));

        entityManager.flush();   // write to the database now
        entityManager.clear();   // forget the cached object, so the next read really comes from the database

        ReviewEmbedding loaded = embeddingRepository.findById(review.getId()).orElseThrow();
        assertThat(loaded.getEmbedding()).containsExactly(0.6f, -0.8f, 0.0123f);
        assertThat(loaded.getModel()).isEqualTo("test-model");
        assertThat(loaded.getReviewId()).isEqualTo(review.getId());   // the key is the review's own id
    }

    @Test
    void deletingTheReview_deletesItsVector() {
        Review review = review("quiet cafe");
        embeddingRepository.saveAndFlush(new ReviewEmbedding(review, "test-model", new float[]{1f}));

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
        embeddingRepository.saveAndFlush(new ReviewEmbedding(embedded, "test-model", new float[]{1f}));

        assertThat(embeddingRepository.findReviewsWithoutEmbedding(0L, Limit.of(10)))
                .extracting(Review::getId)
                .containsExactly(first.getId(), second.getId());

        assertThat(embeddingRepository.findReviewsWithoutEmbedding(0L, Limit.of(1)))   // batches respect the limit
                .extracting(Review::getId)
                .containsExactly(first.getId());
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
