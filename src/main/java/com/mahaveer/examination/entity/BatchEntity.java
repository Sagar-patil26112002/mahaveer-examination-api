package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "batches")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institute_id", nullable = false)
    private Long instituteId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "target_exam_code", nullable = false, length = 60)
    private String targetExamCode;

    @Column(name = "academic_year", nullable = false, length = 20)
    private String academicYear;

    @Column(name = "seat_cap", nullable = false)
    @Builder.Default
    private Integer seatCap = 100;

    @Column(name = "teacher_user_id")
    private Long teacherUserId;

    @Column(name = "is_archived", nullable = false)
    @Builder.Default
    private Boolean isArchived = false;
}
