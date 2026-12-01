package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "exam_definitions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExamDefinitionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 60)
    private String code;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 80)
    private String category;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "default_correct_marks", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal defaultCorrectMarks = new BigDecimal("4.00");

    @Column(name = "default_incorrect_marks", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal defaultIncorrectMarks = new BigDecimal("-1.00");

    @Column(name = "default_duration_minutes", nullable = false)
    @Builder.Default
    private Integer defaultDurationMinutes = 60;

    @Column(name = "subjects_csv", length = 500)
    private String subjectsCsv;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "exam_definition_subjects",
            joinColumns = @JoinColumn(name = "exam_definition_id"),
            inverseJoinColumns = @JoinColumn(name = "subject_id"))
    @OrderBy("name ASC")
    @Builder.Default
    private Set<SubjectEntity> linkedSubjects = new LinkedHashSet<>();

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;
}
