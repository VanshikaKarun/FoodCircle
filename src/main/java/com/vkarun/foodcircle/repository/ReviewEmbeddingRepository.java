package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewEmbedding;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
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

    // One search hit: which review, and how far its vector is from the question's (cosine distance, 0 = same meaning).
    // An interface: Spring Data fills it from the columns named review_id and distance.
    interface Neighbour {
        Long getReviewId();

        double getDistance();
    }

    // One hit of findClosestInPlaces: which review, of which place, how far.
    interface PlaceNeighbour {
        Long getReviewId();
        Long getPlaceId();
        double getDistance();
    }

    // Semantic search (D41): the `limit` review vectors closest to the question's vector, closest first.
    // <=> is pgvector's cosine distance. Only vectors of the given model: vectors of different models are not comparable.
    // The float[] arrives as real[]; cast(... as vector) turns it into a pgvector value (cast checked 2026-12-02).
    @Query(nativeQuery = true, value = """
            select e.review_id as reviewId, e.embedding <=> cast(:vector as vector) as distance
            from review_embeddings e
            where e.model = :model
            order by distance
            limit :limit""")
    List<Neighbour> findClosest(@Param("vector") float[] vector, @Param("model") String model, @Param("limit") int limit);

    // Semantic ranking inside chosen places (assistant PLACE path): the `limit` reviews of these places whose vectors are
    // closest to the question's, closest first, only vectors of the given model. placeIds must not be empty: "in ()" is
    // invalid SQL.
    @Query(nativeQuery = true, value = """
            select e.review_id as reviewId, e.embedding <=> cast(:vector as vector) as distance, r.place_id as placeId
            from review_embeddings e
            join reviews r on r.id = e.review_id
            where r.place_id in (:placeIds)
              and e.model = :model
            order by distance
            limit :limit""")
    List<PlaceNeighbour> findClosestInPlaces(@Param("vector") float[] vector, @Param("model") String model,
                                             @Param("placeIds") Collection<Long> placeIds, @Param("limit") int limit);

    // One row of findTopPlacesForTopic: one place and how its on-topic reviews rate.
    interface PlaceTopicScore {
        Long getPlaceId();
        long getTopicReviewCount();
        double getTopicRating();
    }

    // Assistant NEARBY path (user decisions 2026-12-06): the best places for a topic among the given places.
    // A review is on topic when its similarity (1 - cosine distance) is at least minSimilarity. PostgreSQL groups the
    // on-topic reviews per place, keeps places with at least minReviews of them, and ranks by topicRating = the average
    // rating of those on-topic reviews; ties: more on-topic reviews, then place id.
    // Which rating: aspect "FOOD" -> food_rating, "AMBIENCE" -> ambience_rating, "OVERALL" -> the D13 overall. A review
    // without the chosen rating (ratings are optional) counts with its overall rating instead (the coalesce).
    // Only `limit` rows come back, however many reviews match. placeIds must not be empty: "in ()" is invalid SQL.
    @Query(nativeQuery = true, value = """
            select r.place_id as placeId,
                   count(*) as topicReviewCount,
                   cast(avg(coalesce(
                           case :aspect when 'FOOD' then cast(r.food_rating as numeric)
                                        when 'AMBIENCE' then cast(r.ambience_rating as numeric) end,
                           round(cast(coalesce(r.food_rating, 0) + coalesce(r.ambience_rating, 0) as numeric)
                                 / nullif(cast(r.food_rating is not null as int) + cast(r.ambience_rating is not null as int), 0),
                                 1))) as double precision) as topicRating
            from review_embeddings e
            join reviews r on r.id = e.review_id
            where r.place_id in (:placeIds)
              and e.model = :model
              and 1 - (e.embedding <=> cast(:vector as vector)) >= :minSimilarity
            group by r.place_id
            having count(*) >= :minReviews
            order by topicRating desc, topicReviewCount desc, r.place_id
            limit :limit""")
    List<PlaceTopicScore> findTopPlacesForTopic(@Param("vector") float[] vector, @Param("model") String model,
                                                @Param("placeIds") Collection<Long> placeIds, @Param("aspect") String aspect,
                                                @Param("minSimilarity") double minSimilarity,
                                                @Param("minReviews") int minReviews, @Param("limit") int limit);
}
