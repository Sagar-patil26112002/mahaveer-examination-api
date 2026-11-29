package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "payment_gateway_configs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentGatewayConfigEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    @Builder.Default
    private String provider = "TEST_SANDBOX";

    @Column(nullable = false, length = 20)
    @Builder.Default
    private String mode = "TEST";

    @Column(name = "key_id", length = 190)
    private String keyId;

    @Column(name = "key_secret", length = 255)
    private String keySecret;

    @Column(name = "webhook_secret", length = 255)
    private String webhookSecret;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Instant updatedAt = Instant.now();
}
