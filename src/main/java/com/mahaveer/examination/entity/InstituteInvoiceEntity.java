package com.mahaveer.examination.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "institute_invoices")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InstituteInvoiceEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_number", nullable = false, unique = true, length = 60)
    private String invoiceNumber;

    @Column(name = "gateway_order_id", length = 64, unique = true)
    private String gatewayOrderId;

    @Column(name = "institute_id", nullable = false)
    private Long instituteId;

    @Column(name = "billing_period", nullable = false, length = 100)
    private String billingPeriod;

    @Column(name = "invoice_type", nullable = false, length = 30)
    @Builder.Default
    private String invoiceType = "PER_STUDENT";

    @Column(name = "eligible_students", nullable = false)
    @Builder.Default
    private Integer eligibleStudents = 0;

    @Column(name = "amount_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal amountInr;

    @Column(nullable = false, length = 30)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "issued_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant issuedAt = Instant.now();
}
