package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class BillingService {

    private final ExternalProductPlanRepository productRepository;
    private final ExternalOrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final ExamEntitlementRepository entitlementRepository;
    private final InstituteInvoiceRepository invoiceRepository;
    private final InstituteEnrollmentRepository enrollmentRepository;
    private final AuditLogRepository auditLogRepository;
    private final PaymentGatewayConfigRepository gatewayConfigRepository;

    public List<ExternalOrderEntity> listMyExternalOrders(Long userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public List<ExamEntitlementEntity> listMyEntitlements(Long userId) {
        return entitlementRepository.findByUserIdAndStatus(userId, "ACTIVE");
    }

    public List<InstituteInvoiceEntity> listAllInvoices() {
        return invoiceRepository.findAll();
    }

    public List<ExternalOrderEntity> listAllExternalOrders() {
        return orderRepository.findAll();
    }

    public List<ExternalProductPlanEntity> listExternalProducts() {
        return productRepository.findAll();
    }

    @Transactional
    public ExternalOrderEntity createExternalOrder(CreateExternalOrderRequest req, AuthPrincipal principal) {
        ExternalProductPlanEntity product = productRepository.findById(req.productId())
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + req.productId()));

        return orderRepository.save(ExternalOrderEntity.builder()
                .orderNumber("ORD-EXT-" + System.currentTimeMillis())
                .userId(principal.userId())
                .productId(product.getId())
                .amountInr(product.getPriceInr())
                .status("PENDING")
                .build());
    }

    /**
     * PAY-01 & PAY-02: Idempotent payment webhook.
     * - Duplicate gatewayRef is a safe no-op (no duplicate payment or entitlement).
     * - FAILED/PENDING status never grants paid access.
     * - SUCCESS activates exam_entitlements strictly for the external purchaser.
     */
    @Transactional
    public PaymentEntity processExternalPaymentWebhook(PaymentWebhookRequest req) {
        Optional<PaymentEntity> existing = paymentRepository.findByGatewayRef(req.gatewayRef().trim());
        if (existing.isPresent()) {
            return existing.get();
        }

        ExternalOrderEntity order = orderRepository.findByOrderNumber(req.orderNumber().trim())
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + req.orderNumber()));

        String status = req.status().trim().toUpperCase();
        PaymentEntity payment = paymentRepository.save(PaymentEntity.builder()
                .payerType("EXTERNAL_STUDENT")
                .payerId(order.getUserId())
                .externalOrderId(order.getId())
                .gatewayRef(req.gatewayRef().trim())
                .amountInr(order.getAmountInr())
                .status(status)
                .build());

        if ("SUCCESS".equals(status) || "PAID".equals(status)) {
            order.setStatus("PAID");
            orderRepository.save(order);

            ExternalProductPlanEntity product = productRepository.findById(order.getProductId()).orElseThrow();
            entitlementRepository.save(ExamEntitlementEntity.builder()
                    .userId(order.getUserId())
                    .sourceType("EXTERNAL_ORDER")
                    .sourceId(order.getId())
                    .examCode(product.getExamCode())
                    .attemptLimit(5)
                    .status("ACTIVE")
                    .validUntil(Instant.now().plus(product.getValidityDays(), ChronoUnit.DAYS))
                    .build());

            auditLogRepository.save(AuditLogEntity.builder()
                    .actorUserId(order.getUserId())
                    .actorRole("SYSTEM")
                    .actionType("EXTERNAL_ENTITLEMENT_ACTIVATED")
                    .scope("External")
                    .detail("Order " + order.getOrderNumber() + " verified; activated " + product.getExamCode())
                    .build());
        } else {
            order.setStatus("FAILED");
            orderRepository.save(order);
            auditLogRepository.save(AuditLogEntity.builder()
                    .actorUserId(order.getUserId())
                    .actorRole("SYSTEM")
                    .actionType("EXTERNAL_PAYMENT_FAILED")
                    .scope("External")
                    .detail("Order " + order.getOrderNumber() + " failed/pending; no access granted (PAY-01)")
                    .build());
        }
        return payment;
    }

    /**
     * BILL-01: Per-student billing snapshot strictly on the institute invoice ledger.
     */
    @Transactional
    public InstituteInvoiceEntity generateInstituteInvoice(Long instituteId, GenerateInstituteInvoiceRequest req) {
        int eligible = (int) enrollmentRepository.countByInstituteIdAndStatus(instituteId, "ACTIVE");
        BigDecimal total = req.pricePerStudentInr().multiply(BigDecimal.valueOf(eligible));

        return invoiceRepository.save(InstituteInvoiceEntity.builder()
                .invoiceNumber("INV-INST-" + System.currentTimeMillis())
                .instituteId(instituteId)
                .billingPeriod(req.billingPeriod().trim())
                .eligibleStudents(eligible)
                .amountInr(total)
                .status("PENDING")
                .build());
    }

    public List<InstituteInvoiceEntity> listInstituteInvoices(Long instituteId) {
        return invoiceRepository.findByInstituteIdOrderByIssuedAtDesc(instituteId);
    }

    private PaymentGatewayConfigEntity getOrCreateGatewayConfig() {
        return gatewayConfigRepository.findFirstByOrderByIdAsc()
                .orElseGet(() -> gatewayConfigRepository.save(PaymentGatewayConfigEntity.builder()
                        .provider("TEST_SANDBOX")
                        .mode("TEST")
                        .isActive(false)
                        .build()));
    }

    private String maskSecret(String secret) {
        if (secret == null || secret.isBlank()) return "";
        if (secret.length() <= 4) return "••••";
        return "••••" + secret.substring(secret.length() - 4);
    }

    public Map<String, Object> getAdminGatewayConfig() {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", cfg.getId());
        out.put("provider", cfg.getProvider());
        out.put("mode", cfg.getMode());
        out.put("keyId", cfg.getKeyId() != null ? cfg.getKeyId() : "");
        out.put("hasKeySecret", cfg.getKeySecret() != null && !cfg.getKeySecret().isBlank());
        out.put("maskedKeySecret", maskSecret(cfg.getKeySecret()));
        out.put("hasWebhookSecret", cfg.getWebhookSecret() != null && !cfg.getWebhookSecret().isBlank());
        out.put("maskedWebhookSecret", maskSecret(cfg.getWebhookSecret()));
        out.put("isActive", cfg.getIsActive());
        out.put("updatedAt", cfg.getUpdatedAt());
        return out;
    }

    @Transactional
    public Map<String, Object> updateGatewayConfig(UpdateGatewayConfigRequest req, AuthPrincipal principal) {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        cfg.setProvider(req.provider().trim().toUpperCase());
        cfg.setMode(req.mode().trim().toUpperCase());
        if (req.keyId() != null) {
            cfg.setKeyId(req.keyId().trim());
        }
        if (req.keySecret() != null && !req.keySecret().isBlank()) {
            cfg.setKeySecret(req.keySecret().trim());
        }
        if (req.webhookSecret() != null && !req.webhookSecret().isBlank()) {
            cfg.setWebhookSecret(req.webhookSecret().trim());
        }
        if (req.isActive() != null) {
            cfg.setIsActive(req.isActive());
        }
        cfg.setUpdatedAt(Instant.now());
        gatewayConfigRepository.save(cfg);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole("PLATFORM_ADMIN")
                .actionType("GATEWAY_CONFIG_UPDATED")
                .scope("Billing")
                .detail("Updated payment gateway config: " + cfg.getProvider() + " (" + cfg.getMode() + ")")
                .build());
        return getAdminGatewayConfig();
    }

    public Map<String, Object> getPublicGatewayConfig() {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", cfg.getProvider());
        out.put("mode", cfg.getMode());
        out.put("keyId", cfg.getKeyId() != null ? cfg.getKeyId() : "");
        out.put("isActive", cfg.getIsActive());
        return out;
    }

    @Transactional
    public Map<String, Object> initiateExternalCheckout(CreateExternalOrderRequest req, AuthPrincipal principal) {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        if (!Boolean.TRUE.equals(cfg.getIsActive())) {
            throw new IllegalStateException("Payment gateway is currently disabled by Platform Admin");
        }
        ExternalOrderEntity order = createExternalOrder(req, principal);
        long amountPaise = order.getAmountInr().multiply(BigDecimal.valueOf(100)).longValue();
        String gatewayOrderId = "sbx_order_" + order.getOrderNumber();

        if ("RAZORPAY".equalsIgnoreCase(cfg.getProvider())
                && cfg.getKeyId() != null && !cfg.getKeyId().isBlank()
                && cfg.getKeySecret() != null && !cfg.getKeySecret().isBlank()) {
            gatewayOrderId = createRazorpayOrder(cfg.getKeyId(), cfg.getKeySecret(), amountPaise, order.getOrderNumber());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("orderNumber", order.getOrderNumber());
        out.put("amountInr", order.getAmountInr());
        out.put("amountPaise", amountPaise);
        out.put("currency", "INR");
        out.put("gatewayOrderId", gatewayOrderId);
        out.put("provider", cfg.getProvider());
        out.put("mode", cfg.getMode());
        out.put("keyId", cfg.getKeyId() != null ? cfg.getKeyId() : "");
        return out;
    }

    private String createRazorpayOrder(String keyId, String keySecret, long amountPaise, String receipt) {
        try {
            String auth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            String body = String.format(
                    "{\"amount\":%d,\"currency\":\"INR\",\"receipt\":\"%s\"}",
                    amountPaise, receipt
            );
            HttpRequest httpReq = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.razorpay.com/v1/orders"))
                    .header("Authorization", "Basic " + auth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = HttpClient.newHttpClient().send(httpReq, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IllegalStateException("Razorpay order creation failed (HTTP " + resp.statusCode() + "): " + resp.body());
            }
            // Extract "id":"order_..."
            String json = resp.body();
            int idx = json.indexOf("\"id\"");
            if (idx >= 0) {
                int q1 = json.indexOf('"', json.indexOf(':', idx) + 1);
                int q2 = json.indexOf('"', q1 + 1);
                if (q1 >= 0 && q2 > q1) {
                    return json.substring(q1 + 1, q2);
                }
            }
            throw new IllegalStateException("Razorpay response missing order id");
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to reach Razorpay API: " + ex.getMessage());
        }
    }

    @Transactional
    public PaymentEntity verifyExternalGatewayPayment(VerifyGatewayPaymentRequest req) {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        String requestedStatus = req.status() != null ? req.status().trim().toUpperCase() : "SUCCESS";

        if ("FAILED".equals(requestedStatus)) {
            return processExternalPaymentWebhook(new PaymentWebhookRequest(req.orderNumber(), req.gatewayPaymentId(), "FAILED"));
        }

        if ("RAZORPAY".equalsIgnoreCase(cfg.getProvider())) {
            if (cfg.getKeySecret() == null || cfg.getKeySecret().isBlank() || req.gatewaySignature() == null) {
                throw new IllegalArgumentException("Missing Razorpay signature or key secret");
            }
            String expected = hmacSha256Hex(req.gatewayOrderId() + "|" + req.gatewayPaymentId(), cfg.getKeySecret());
            if (!expected.equalsIgnoreCase(req.gatewaySignature().trim())) {
                throw new IllegalArgumentException("Invalid Razorpay payment signature");
            }
        }

        return processExternalPaymentWebhook(new PaymentWebhookRequest(req.orderNumber(), req.gatewayPaymentId(), "SUCCESS"));
    }

    @Transactional
    public Map<String, Object> initiateInstituteInvoiceCheckout(Long instituteId, String invoiceNumber) {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        if (!Boolean.TRUE.equals(cfg.getIsActive())) {
            throw new IllegalStateException("Payment gateway is currently disabled by Platform Admin");
        }
        InstituteInvoiceEntity inv = invoiceRepository.findByInvoiceNumber(invoiceNumber.trim())
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found: " + invoiceNumber));
        if (!inv.getInstituteId().equals(instituteId)) {
            throw new IllegalArgumentException("Invoice does not belong to institute " + instituteId);
        }
        if ("PAID".equalsIgnoreCase(inv.getStatus())) {
            throw new IllegalStateException("Invoice is already PAID");
        }

        long amountPaise = inv.getAmountInr().multiply(BigDecimal.valueOf(100)).longValue();
        String gatewayOrderId = "sbx_inv_" + inv.getInvoiceNumber();
        if ("RAZORPAY".equalsIgnoreCase(cfg.getProvider())
                && cfg.getKeyId() != null && !cfg.getKeyId().isBlank()
                && cfg.getKeySecret() != null && !cfg.getKeySecret().isBlank()) {
            gatewayOrderId = createRazorpayOrder(cfg.getKeyId(), cfg.getKeySecret(), amountPaise, inv.getInvoiceNumber());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("invoiceNumber", inv.getInvoiceNumber());
        out.put("amountInr", inv.getAmountInr());
        out.put("amountPaise", amountPaise);
        out.put("currency", "INR");
        out.put("gatewayOrderId", gatewayOrderId);
        out.put("provider", cfg.getProvider());
        out.put("mode", cfg.getMode());
        out.put("keyId", cfg.getKeyId() != null ? cfg.getKeyId() : "");
        return out;
    }

    @Transactional
    public InstituteInvoiceEntity verifyInstituteInvoicePayment(
            Long instituteId,
            String invoiceNumber,
            VerifyGatewayPaymentRequest req,
            AuthPrincipal principal
    ) {
        Optional<PaymentEntity> existing = paymentRepository.findByGatewayRef(req.gatewayPaymentId().trim());
        InstituteInvoiceEntity inv = invoiceRepository.findByInvoiceNumber(invoiceNumber.trim())
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found: " + invoiceNumber));
        if (!inv.getInstituteId().equals(instituteId)) {
            throw new IllegalArgumentException("Invoice does not belong to institute " + instituteId);
        }
        if (existing.isPresent()) {
            return inv;
        }

        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        if ("RAZORPAY".equalsIgnoreCase(cfg.getProvider())) {
            if (cfg.getKeySecret() == null || cfg.getKeySecret().isBlank() || req.gatewaySignature() == null) {
                throw new IllegalArgumentException("Missing Razorpay signature or key secret");
            }
            String expected = hmacSha256Hex(req.gatewayOrderId() + "|" + req.gatewayPaymentId(), cfg.getKeySecret());
            if (!expected.equalsIgnoreCase(req.gatewaySignature().trim())) {
                throw new IllegalArgumentException("Invalid Razorpay payment signature");
            }
        }

        paymentRepository.save(PaymentEntity.builder()
                .payerType("INSTITUTE")
                .payerId(instituteId)
                .invoiceId(inv.getId())
                .gatewayRef(req.gatewayPaymentId().trim())
                .amountInr(inv.getAmountInr())
                .status("SUCCESS")
                .build());

        inv.setStatus("PAID");
        InstituteInvoiceEntity saved = invoiceRepository.save(inv);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole(principal != null ? principal.role().name() : "INSTITUTE_ADMIN")
                .actionType("INSTITUTE_INVOICE_PAID")
                .scope("Billing")
                .detail("Institute invoice " + inv.getInvoiceNumber() + " paid via " + cfg.getProvider())
                .build());
        return saved;
    }

    public boolean verifyWebhookSignature(String rawBody, String signatureHeader) {
        PaymentGatewayConfigEntity cfg = getOrCreateGatewayConfig();
        if (cfg.getWebhookSecret() == null || cfg.getWebhookSecret().isBlank()) return false;
        if (signatureHeader == null || signatureHeader.isBlank()) return false;
        String expected = hmacSha256Hex(rawBody, cfg.getWebhookSecret());
        return expected.equalsIgnoreCase(signatureHeader.trim());
    }

    private String hmacSha256Hex(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HMAC calculation failed", e);
        }
    }
}
