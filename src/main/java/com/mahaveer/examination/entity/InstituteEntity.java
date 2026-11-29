package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "institutes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InstituteEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 120)
    private String city;

    @Column(name = "primary_admin_user_id")
    private Long primaryAdminUserId;

    @Column(nullable = false, length = 40)
    @Builder.Default
    private String status = "PENDING_VERIFICATION";

    @Column(name = "pricing_model", nullable = false, length = 40)
    @Builder.Default
    private String pricingModel = "PER_STUDENT";

    @Column(name = "seat_limit", nullable = false)
    @Builder.Default
    private Integer seatLimit = 100;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
