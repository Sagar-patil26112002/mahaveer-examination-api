package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "tests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 220)
    private String title;

    @Column(length = 300)
    private String subtitle;

    @Column(name = "exam_code", nullable = false, length = 60)
    private String examCode;

    @Column(nullable = false, length = 40)
    private String category;

    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes;

    @Column(name = "shuffle_questions", nullable = false)
    private boolean shuffleQuestions;

    @Column(name = "shuffle_choices", nullable = false)
    private boolean shuffleChoices;

    @Column(name = "record_activity", nullable = false)
    private boolean recordActivity;

    @Column(name = "strict_mode", nullable = false)
    private boolean strictMode;

    @Column(name = "opens_at")
    private Instant opensAt;

    @Column(name = "closes_at")
    private Instant closesAt;

    @Column(name = "release_scores_at")
    private Instant releaseScoresAt;

    @Column(name = "release_solutions_at")
    private Instant releaseSolutionsAt;

    @Column(name = "correct_marks", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal correctMarks = new BigDecimal("4.00");

    @Column(name = "incorrect_marks", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal incorrectMarks = new BigDecimal("-1.00");

    @Column(name = "unattempted_marks", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal unattemptedMarks = BigDecimal.ZERO;

    @Column(name = "access_scope", nullable = false, length = 40)
    private String accessScope;

    @Column(name = "price_inr", precision = 10, scale = 2)
    private BigDecimal priceInr;

    @Column(name = "attempt_limit", nullable = false)
    @Builder.Default
    private Integer attemptLimit = 1;

    @Column(name = "owner_institute_id")
    private Long ownerInstituteId;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
