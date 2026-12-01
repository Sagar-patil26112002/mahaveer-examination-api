package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "test_attempts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestAttemptEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "test_id", nullable = false)
    private Long testId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "entitlement_id")
    private Long entitlementId;

    @Column(name = "assignment_id")
    private Long assignmentId;

    @Column(nullable = false, length = 30)
    @Builder.Default
    private String status = "IN_PROGRESS";

    @Column(nullable = false, precision = 7, scale = 2)
    @Builder.Default
    private BigDecimal score = BigDecimal.ZERO;

    @Column(name = "max_score", nullable = false, precision = 7, scale = 2)
    @Builder.Default
    private BigDecimal maxScore = BigDecimal.ZERO;

    @Column(name = "correct_count", nullable = false)
    @Builder.Default
    private Integer correctCount = 0;

    @Column(name = "incorrect_count", nullable = false)
    @Builder.Default
    private Integer incorrectCount = 0;

    @Column(name = "unattempted_count", nullable = false)
    @Builder.Default
    private Integer unattemptedCount = 0;

    @Column(name = "started_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant startedAt = Instant.now();

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "draft_answers", columnDefinition = "TEXT")
    private String draftAnswers;

    @Column(name = "draft_saved_at")
    private Instant draftSavedAt;

    @Column(name = "strict_violations", nullable = false)
    private int strictViolations;

    @Column(name = "editor_id", length = 36)
    private String editorId;

    @Column(name = "shuffle_seed", updatable = false)
    private Long shuffleSeed;

    @Column(name = "submitted_at")
    private Instant submittedAt;
}
