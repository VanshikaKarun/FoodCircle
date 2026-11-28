package com.vkarun.foodcircle.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

// The meaning-vector of one review (D41, storage decisions 2026-11-28). Derived data, kept apart from reviews so the
// feed and review lists never load it; no row = not embedded yet. One vector per review.
@Entity
@Table(name = "review_embeddings")
public class ReviewEmbedding {

    // The primary key IS the review's id (no counter of its own): one vector per review.
    @Id
    @Column(name = "review_id")
    private Long reviewId;

    // @MapsId: take the id above from this review. Deleting the review deletes its vector (database cascade).
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Review review;

    // Which model made the vector. Vectors of different models cannot be compared, so the search filters on it.
    @Column(name = "model", nullable = false, length = 100)
    private String model;

    // 768 numbers for nomic-embed-text, normalised to length 1 before saving (PostgreSQL array of 4-byte floats).
    @Column(name = "embedding", nullable = false)
    private float[] embedding;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ReviewEmbedding() {
        // for JPA
    }

    public ReviewEmbedding(Review review, String model, float[] embedding) {
        this.review = review;
        this.model = model;
        this.embedding = embedding;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);   // PostgreSQL's precision
    }

    public Long getReviewId() {
        return reviewId;
    }

    public Review getReview() {
        return review;
    }

    public String getModel() {
        return model;
    }

    public float[] getEmbedding() {
        return embedding;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
