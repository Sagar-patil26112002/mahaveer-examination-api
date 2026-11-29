package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "question_mappings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QuestionMappingEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "board_name", nullable = false, length = 100)
    private String boardName;

    @Column(name = "class_level", nullable = false, length = 50)
    private String classLevel;

    @Column(name = "exam_code", nullable = false, length = 60)
    private String examCode;
}
