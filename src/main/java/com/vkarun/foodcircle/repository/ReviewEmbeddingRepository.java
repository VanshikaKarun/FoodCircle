package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewEmbedding;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

// The key type is Long because a ReviewEmbedding's id is its review's id.
public interface ReviewEmbeddingRepository extends JpaRepository<ReviewEmbedding, Long> {

    // Reviews that have no vector yet and an id above afterId, oldest id first, at most `limit` of them.
    // "not exists": keep a review only if no review_embeddings row points to it.
    // afterId: the backfill passes the last id it handled, so a review it skipped (nothing to embed) is not fetched
    // again in the next batch; without it the loop would never end. Start with 0.
    @Query("""
            select r from Review r
            where r.id > :afterId
              and not exists (select 1 from ReviewEmbedding e where e.review = r)
            order by r.id""")
    List<Review> findReviewsWithoutEmbedding(@Param("afterId") long afterId, Limit limit);
}
