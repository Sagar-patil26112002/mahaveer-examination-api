package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "student_answers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentAnswerEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_id", nullable = false)
    private Long attemptId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "selected_option", length = 1)
    private String selectedOption;

    @Column(name = "palette_state", nullable = false, length = 40)
    @Builder.Default
    private String paletteState = "NOT_VISITED";

    @Column(name = "time_spent_sec", nullable = false)
    @Builder.Default
    private Integer timeSpentSec = 0;
}
