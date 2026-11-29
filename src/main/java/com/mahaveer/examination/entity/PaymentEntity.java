package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payer_type", nullable = false, length = 30)
    private String payerType;

    @Column(name = "payer_id", nullable = false)
    private Long payerId;

    @Column(name = "invoice_id")
    private Long invoiceId;

    @Column(name = "external_order_id")
    private Long externalOrderId;

    @Column(name = "gateway_ref", unique = true, length = 120)
    private String gatewayRef;

    @Column(name = "amount_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal amountInr;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
