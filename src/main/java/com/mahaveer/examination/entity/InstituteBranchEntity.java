package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "institute_branches")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InstituteBranchEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institute_id", nullable = false)
    private Long instituteId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(length = 120)
    private String city;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}
