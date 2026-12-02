package com.vkarun.foodcircle.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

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

    // 768 numbers for nomic-embed-text, normalised to length 1 before saving.
    // Stored as pgvector's vector(768) (was real[] until 2026-12-02), so PostgreSQL can rank by distance itself.
    // Every vector in this column must have exactly 768 numbers: a model with another size needs a schema change.
    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = 768)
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
