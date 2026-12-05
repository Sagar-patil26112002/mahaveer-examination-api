package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.AuditLogEntity;
import com.mahaveer.examination.entity.InstituteInvoiceEntity;
import com.mahaveer.examination.repository.AuditLogRepository;
import com.mahaveer.examination.repository.InstituteInvoiceRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InstituteAiCommercialService {
    private static final long MAX_FEE_PAISE = 999_999_999_999L;
    private final JdbcTemplate jdbc;
    private final InstituteInvoiceRepository invoices;
    private final InstituteOperationsService institutes;
    private final AuditLogRepository audit;

    @Value("${app.ai.institute-pilot-enabled:false}")
    private boolean pilotEnabled;

    public Optional<Long> monthlyFee(long instituteId) {
        return jdbc.query("""
                SELECT monthly_fee_paise FROM institute_ai_software_prices WHERE institute_id = ?
                """, (row, index) -> row.getLong(1), instituteId).stream().findFirst();
    }

    Optional<Long> lockedMonthlyFee(long instituteId) {
        return jdbc.query("""
                SELECT monthly_fee_paise FROM institute_ai_software_prices WHERE institute_id = ? FOR UPDATE
                """, (row, index) -> row.getLong(1), instituteId).stream().findFirst();
    }

    @Transactional
    public void savePrice(long instituteId, long monthlyFeePaise, AuthPrincipal principal) {
        InstituteAiPilotService.requirePlatformAdmin(principal);
        institutes.requireActiveInstituteAccess(instituteId, principal);
        if (monthlyFeePaise < 0 || monthlyFeePaise > MAX_FEE_PAISE) {
            throw new IllegalArgumentException("Monthly software price is outside the supported range");
        }
        lockInstitute(instituteId);
        jdbc.update("""
                INSERT INTO institute_ai_software_prices (institute_id, monthly_fee_paise) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE monthly_fee_paise = ?
                """, instituteId, monthlyFeePaise, monthlyFeePaise);
        audit.save(AuditLogEntity.builder().actorUserId(principal.userId()).actorRole(principal.role().name())
                .actionType("INSTITUTE_AI_PRICE_UPDATED").scope("AI Billing")
                .detail("Institute " + instituteId + " monthly software price paise " + monthlyFeePaise).build());
    }

    @Transactional
    public InstituteInvoiceEntity issueInvoice(long instituteId, YearMonth month, AuthPrincipal principal) {
        InstituteAiPilotService.requirePlatformAdmin(principal);
        institutes.requireActiveInstituteAccess(instituteId, principal);
        lockInstitute(instituteId);
        String invoiceNumber = "INV-AI-" + instituteId + "-" + month;
        return invoices.findForUpdateByInvoiceNumber(invoiceNumber).orElseGet(() -> {
            if (!pilotEnabled || !jdbc.query("""
                    SELECT enabled FROM institute_ai_connections WHERE institute_id = ? FOR UPDATE
                    """, (row, index) -> row.getBoolean(1), instituteId).stream().findFirst().orElse(false)) {
                throw new IllegalStateException("Enable the institute AI pilot before issuing a software invoice");
            }
            long fee = lockedMonthlyFee(instituteId).filter(price -> price > 0)
                    .orElseThrow(() -> new IllegalStateException("Set a paid monthly software price to issue an invoice"));
            InstituteInvoiceEntity invoice = invoices.save(InstituteInvoiceEntity.builder()
                    .invoiceNumber(invoiceNumber)
                    .instituteId(instituteId)
                    .billingPeriod("AI Authoring software - " + month)
                    .invoiceType("AI_SOFTWARE")
                    .amountInr(BigDecimal.valueOf(fee, 2))
                    .build());
            audit.save(AuditLogEntity.builder().actorUserId(principal.userId()).actorRole(principal.role().name())
                    .actionType("INSTITUTE_AI_INVOICE_ISSUED").scope("AI Billing")
                    .detail(invoiceNumber + " software fee paise " + fee).build());
            return invoice;
        });
    }

    void lockInstitute(long instituteId) {
        jdbc.queryForObject("SELECT id FROM institutes WHERE id = ? FOR UPDATE", Long.class, instituteId);
    }
}
