package com.mahaveer.examination.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "subjects")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SubjectEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String name;

    @Column(name = "owner_institute_id")
    private Long ownerInstituteId;

    @JsonIgnore
    @Column(name = "institute_display_name", length = 120)
    private String instituteDisplayName;

    @JsonIgnore
    @Column(name = "institute_normalized_name", length = 120)
    private String instituteNormalizedName;

    public String getName() {
        return ownerInstituteId == null ? name : instituteDisplayName;
    }

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;
}
