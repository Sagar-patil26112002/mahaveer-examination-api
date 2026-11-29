package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "student_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentProfileEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "board_name", length = 100)
    private String boardName;

    @Column(name = "class_level", length = 50)
    private String classLevel;

    @Column(name = "target_exam_code", length = 60)
    private String targetExamCode;

    @Column(name = "guardian_phone", length = 30)
    private String guardianPhone;
}
