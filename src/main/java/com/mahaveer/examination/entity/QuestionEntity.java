package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "questions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QuestionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 60)
    private String code;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "class_level", nullable = false, length = 50)
    private String classLevel;

    @Column(nullable = false, length = 180)
    private String chapter;

    @Column(nullable = false, length = 180)
    private String topic;

    @Column(nullable = false, length = 20)
    private String difficulty;

    @Column(name = "is_pyq", nullable = false)
    @Builder.Default
    private Boolean isPyq = false;

    @Column(name = "practice_only", nullable = false)
    @Builder.Default
    private boolean practiceOnly = false;

    @Column(name = "keep_choice_order", nullable = false)
    private boolean keepChoiceOrder;

    @Column(name = "pyq_tag", length = 80)
    private String pyqTag;

    @Column(name = "source_ref", length = 200)
    private String sourceRef;

    @Column(name = "qa_status", nullable = false, length = 30)
    @Builder.Default
    private String qaStatus = "DRAFT";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String stem;

    @Column(name = "diagram_url", length = 500)
    private String diagramUrl;

    @Column(name = "correct_option", nullable = false, length = 1)
    private String correctOption;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Column(name = "owner_institute_id")
    private Long ownerInstituteId;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
