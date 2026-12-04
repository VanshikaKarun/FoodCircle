package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.entity.Review;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    // Newest first, matching idx_reviews_place_created (place_id, created_at desc, id desc), so the database reads
    // the index in order and stops after `limit` rows. The EntityGraph loads each review's user in the same query.
    @EntityGraph(attributePaths = "user")
    List<Review> findByPlaceIdOrderByCreatedAtDescIdDesc(Long placeId, Limit limit);

    // Semantic search: the reviews behind the search hits, with user, place AND dishes in one query, because the
    // search service works outside a transaction (open-in-view is off), so nothing may be left to load lazily later.
    // No order: the caller puts them back into the order of the search hits.
    @EntityGraph(attributePaths = {"user", "place", "dishes"})
    List<Review> findWithDetailsByIdIn(Collection<Long> ids);

    // ---- The feed: reviews written by the people `me` follows, newest first (fan-out on read, D3). ----
    // Two queries instead of one with an optional cursor: a null parameter in "? is null or ..." confuses PostgreSQL's type inference.

    @EntityGraph(attributePaths = {"user", "place"})
    @Query("""
            select r from Review r
            where r.user.id in (select f.followee.id from Follow f where f.follower.id = :me)
            order by r.createdAt desc, r.id desc""")
    List<Review> findFeedFirstPage(@Param("me") Long me, Limit limit);

    // (createdAt, id) < (cursor) is the cursor rule: strictly older, and for the same instant a smaller id.
    @EntityGraph(attributePaths = {"user", "place"})
    @Query("""
            select r from Review r
            where r.user.id in (select f.followee.id from Follow f where f.follower.id = :me)
              and (r.createdAt, r.id) < (:createdAt, :id)
            order by r.createdAt desc, r.id desc""")
    List<Review> findFeedAfter(@Param("me") Long me, @Param("createdAt") Instant createdAt, @Param("id") Long id, Limit limit);

    // ---- One user's own reviews (uses idx_reviews_user_created). ----

    @EntityGraph(attributePaths = {"user", "place"})
    @Query("select r from Review r where r.user.id = :userId order by r.createdAt desc, r.id desc")
    List<Review> findByUserFirstPage(@Param("userId") Long userId, Limit limit);

    @EntityGraph(attributePaths = {"user", "place"})
    @Query("""
            select r from Review r
            where r.user.id = :userId and (r.createdAt, r.id) < (:createdAt, :id)
            order by r.createdAt desc, r.id desc""")
    List<Review> findByUserAfter(@Param("userId") Long userId, @Param("createdAt") Instant createdAt, @Param("id") Long id, Limit limit);

    // ---- "People I follow who reviewed this place": each followed user's latest review of the place. ----
    // DISTINCT ON (user_id) keeps the first row per user in the given order, i.e. the newest. It is PostgreSQL-specific, which is
    // fine here (D1); the plain-SQL alternative is a correlated subquery or a window function.
    @Query(nativeQuery = true, value = """
            select distinct on (r.user_id) r.*
            from reviews r
            where r.place_id = :placeId
              and r.user_id in (select f.followee_id from follows f where f.follower_id = :me)
            order by r.user_id, r.created_at desc, r.id desc""")
    List<Review> findLatestReviewPerFollowee(@Param("placeId") Long placeId, @Param("me") Long me);

    // ---- Assistant PLACE path: rating numbers per branch (D41, piece 3b-1). ----

    // One row of findRatingStats: the numbers of one place. Averages are null when no review has that kind of rating.
    interface PlaceRatingStats {
        Long getPlaceId();
        long getReviewCount();
        Double getAvgFood();
        Double getAvgAmbience();
        Double getAvgOverall();
    }

    // Count and average ratings of each given place, computed by PostgreSQL (one row per place, not every review).
    // A place without reviews has no row. avg() skips nulls, so avgFood averages only reviews that rated the food.
    // avgOverall uses the D13 rule per review (average of the ratings given, rounded to one decimal, as
    // Review.getOverallRating() does) and then averages those. cast(... as ...) instead of ::type because Hibernate
    // would read ":numeric" as a named parameter. placeIds must not be empty: "in ()" is invalid SQL.
    @Query(nativeQuery = true, value = """
            select r.place_id as placeId,
                   count(*) as reviewCount,
                   cast(avg(r.food_rating) as double precision) as avgFood,
                   cast(avg(r.ambience_rating) as double precision) as avgAmbience,
                   cast(avg(round(
                           cast(coalesce(r.food_rating, 0) + coalesce(r.ambience_rating, 0) as numeric)
                           / nullif(cast(r.food_rating is not null as int) + cast(r.ambience_rating is not null as int), 0),
                           1)) as double precision) as avgOverall
            from reviews r
            where r.place_id in (:placeIds)
            group by r.place_id""")
    List<PlaceRatingStats> findRatingStats(@Param("placeIds") Collection<Long> placeIds);

    // One row of findDishCounts: one dish at one place and how often it was marked liked / disliked.
    interface PlaceDishCount {
        Long getPlaceId();
        String getDish();
        long getLiked();
        long getDisliked();
    }

    // Assistant PLACE path (piece 3b-2): dishes of the given places whose name matches `pattern` (built with
    // PlaceService.likePattern, e.g. "%biryani%"), counted per place. Dishes listed without an opinion (liked null)
    // are not counted (user decision 2026-12-03). Names are grouped ignoring case, because dishes are free text (D12):
    // "Chicken Biryani" and "chicken biryani" are one dish; min() picks one of the spellings to show.
    // Most-mentioned dish first within each place. placeIds must not be empty: "in ()" is invalid SQL.
    @Query(nativeQuery = true, value = """
            select r.place_id as placeId,
                   min(d.dish_name) as dish,
                   count(*) filter (where d.liked) as liked,
                   count(*) filter (where not d.liked) as disliked
            from review_dishes d
            join reviews r on r.id = d.review_id
            where r.place_id in (:placeIds)
              and d.liked is not null
              and d.dish_name ilike :pattern escape '\\'
            group by r.place_id, lower(d.dish_name)
            order by r.place_id, count(*) desc, min(d.dish_name)""")
    List<PlaceDishCount> findDishCounts(@Param("placeIds") Collection<Long> placeIds, @Param("pattern") String pattern);
}
