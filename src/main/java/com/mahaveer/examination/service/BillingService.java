package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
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
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.security.MessageDigest;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class BillingService {

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final InstituteOperationsService instituteOperationsService;
    private final ExamDefinitionRepository examDefinitionRepository;
    private final ExternalProductPlanRepository productRepository;
    private final TestRepository testRepository;
    private final TestAttemptRepository attemptRepository;
    private final UserRepository userRepository;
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
        return entitlementRepository.findCurrentByUserId(userId, Instant.now());
    }

    public List<InstituteInvoiceEntity> listAllInvoices() {
        return invoiceRepository.findAll();
    }

    public List<ExternalOrderEntity> listAllExternalOrders() {
        return orderRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<MonthlyRevenue> monthlyRevenue() {
        ZoneId billingZone = ZoneId.of("Asia/Kolkata");
        YearMonth current = YearMonth.now(billingZone);
        YearMonth first = current.minusMonths(5);
        var totals = new LinkedHashMap<YearMonth, BigDecimal[]>();
        for (YearMonth month = first; !month.isAfter(current); month = month.plusMonths(1)) {
            totals.put(month, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        var payments = paymentRepository.findRevenueAmounts(first.atDay(1).atStartOfDay(billingZone).toInstant(),
                current.plusMonths(1).atDay(1).atStartOfDay(billingZone).toInstant());
        if (payments.isEmpty()) return List.of();
        for (var payment : payments) {
            var month = YearMonth.from(payment.getCreatedAt().atZone(billingZone));
            int type = "INSTITUTE".equals(payment.getPayerType()) ? 0 : 1;
            var amounts = totals.get(month);
            amounts[type] = amounts[type].add(payment.getAmountInr());
        }
        return totals.entrySet().stream()
                .map(entry -> new MonthlyRevenue(entry.getKey().toString(), entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }

    public List<ExternalProductPlanEntity> listExternalProducts() {
        return productRepository.findAll();
    }

    @Transactional
    public ExternalProductPlanEntity createExternalProduct(CreateExternalProductRequest request) {
        String examCode = request.examCode().trim().toUpperCase(Locale.ROOT);
        if (!examDefinitionRepository.existsByCodeIgnoreCaseAndIsActiveTrue(examCode)) {
            throw new IllegalArgumentException("Select an active exam track");
        }
        // Entitlements currently cover all paid tests in the selected track.
        if (!"TEST_SERIES".equals(request.productType())) {
            throw new IllegalArgumentException("Only exam-track test series are supported");
        }
        return productRepository.save(ExternalProductPlanEntity.builder()
                .title(request.title().trim()).productType(request.productType()).examCode(examCode)
                .priceInr(request.priceInr()).validityDays(request.validityDays()).build());
    }

    @Transactional
    public ExternalOrderEntity createExternalOrder(CreateExternalOrderRequest req, AuthPrincipal principal) {
        ExternalProductPlanEntity product = productRepository.findById(req.productId())
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + req.productId()));

        return orderRepository.save(ExternalOrderEntity.builder()
                .orderNumber("ORD-EXT-" + UUID.randomUUID().toString().replace("-", ""))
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
    private PaymentEntity processExternalPaymentWebhook(PaymentWebhookRequest req) {
        ExternalOrderEntity order = orderRepository.findForUpdateByOrderNumber(req.orderNumber().trim())
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));
        Optional<PaymentEntity> existing = paymentRepository.findByGatewayRef(req.gatewayRef().trim());
        if (existing.isPresent()) {
            if (!order.getId().equals(existing.get().getExternalOrderId())) {
                throw new IllegalArgumentException("Payment already belongs to another record");
            }
            return existing.get();
        }
        if ("PAID".equals(order.getStatus())) {
            throw new IllegalStateException("Order is already paid");
        }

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

            var entitlement = ExamEntitlementEntity.builder()
                    .userId(order.getUserId())
                    .sourceType("EXTERNAL_ORDER")
                    .sourceId(order.getId())
                    .status("ACTIVE");
            if (order.getTestId() != null) {
                var test = testRepository.findById(order.getTestId()).orElseThrow();
                entitlement.testId(test.getId()).attemptLimit(test.getAttemptLimit()).validUntil(test.getClosesAt());
            } else {
                var product = productRepository.findById(order.getProductId()).orElseThrow();
                entitlement.examCode(product.getExamCode()).attemptLimit(5)
                        .validUntil(Instant.now().plus(product.getValidityDays(), ChronoUnit.DAYS));
            }
            entitlementRepository.save(entitlement.build());

            auditLogRepository.save(AuditLogEntity.builder()
                    .actorUserId(order.getUserId())
                    .actorRole("SYSTEM")
                    .actionType("EXTERNAL_ENTITLEMENT_ACTIVATED")
                    .scope("External")
                    .detail("Order " + order.getOrderNumber() + " verified; access activated")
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
                .invoiceNumber("INV-INST-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30))
                .instituteId(instituteId)
                .billingPeriod(req.billingPeriod().trim())
                .eligibleStudents(eligible)
                .amountInr(total)
                .status("PENDING")
                .build());
    }

    public List<InstituteInvoiceEntity> listInstituteInvoices(Long instituteId, AuthPrincipal principal) {
        instituteOperationsService.getWorkspace(instituteId, principal);
        return invoiceRepository.findByInstituteIdOrderByIssuedAtDesc(instituteId);
    }

    private PaymentGatewayConfigEntity getGatewayConfig() {
        return gatewayConfigRepository.findFirstByOrderByIdAsc()
                .orElseGet(() -> PaymentGatewayConfigEntity.builder()
                        .provider("TEST_SANDBOX")
                        .mode("TEST")
                        .isActive(false)
                        .build());
    }

    private String maskSecret(String secret) {
        if (secret == null || secret.isBlank()) return "";
        if (secret.length() <= 4) return "••••";
        return "••••" + secret.substring(secret.length() - 4);
    }

    public Map<String, Object> getAdminGatewayConfig() {
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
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
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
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
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", cfg.getProvider());
        out.put("mode", cfg.getMode());
        out.put("keyId", cfg.getKeyId() != null ? cfg.getKeyId() : "");
        out.put("isActive", cfg.getIsActive());
        return out;
    }

    @Transactional
    public Map<String, Object> initiateExternalCheckout(CreateExternalOrderRequest req, AuthPrincipal principal) {
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
        requireRazorpay(cfg);
        return createCheckout(cfg, createExternalOrder(req, principal));
    }

    @Transactional
    public Map<String, Object> initiateExamCheckout(Long testId, AuthPrincipal principal) {
        userRepository.findForUpdateById(principal.userId())
                .orElseThrow(() -> new AccessDeniedException("Student account is unavailable"));
        var test = testRepository.findById(testId)
                .orElseThrow(() -> new IllegalArgumentException("Exam not found"));
        if (test.getOwnerInstituteId() != null
                || !List.of("EXTERNAL_PAID", "SHARED_PLATFORM").contains(test.getAccessScope())
                || test.getPriceInr() == null || test.getPriceInr().signum() <= 0) {
            throw new IllegalArgumentException("This exam is unavailable for individual purchase");
        }
        Instant now = Instant.now();
        if (test.getClosesAt() != null && !now.isBefore(test.getClosesAt())) {
            throw new IllegalStateException("This exam has closed and can no longer be purchased");
        }
        if (attemptRepository.countByUserIdAndTestId(principal.userId(), testId) >= test.getAttemptLimit()
                || listMyEntitlements(principal.userId()).stream().anyMatch(entitlement ->
                    testId.equals(entitlement.getTestId())
                        || (entitlement.getTestId() == null && test.getExamCode().equals(entitlement.getExamCode())))) {
            throw new IllegalStateException("You already have access to this exam or have used all attempts");
        }
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
        requireRazorpay(cfg);
        ExternalOrderEntity order = orderRepository
                .findFirstByUserIdAndTestIdAndStatusAndCheckoutKeyIdAndAmountInrOrderByIdDesc(
                        principal.userId(), testId, "PENDING", cfg.getKeyId(), test.getPriceInr())
                .orElseGet(() -> orderRepository.save(ExternalOrderEntity.builder()
                .orderNumber("ORD-EXT-" + UUID.randomUUID().toString().replace("-", ""))
                .userId(principal.userId())
                .testId(testId)
                .checkoutKeyId(cfg.getKeyId())
                .amountInr(test.getPriceInr())
                .build()));
        return createCheckout(cfg, order);
    }

    private Map<String, Object> createCheckout(PaymentGatewayConfigEntity cfg, ExternalOrderEntity order) {
        long amountPaise = order.getAmountInr().movePointRight(2).longValueExact();
        if (order.getGatewayOrderId() == null) {
            order.setGatewayOrderId(createRazorpayOrder(cfg, amountPaise, order.getOrderNumber()));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("orderNumber", order.getOrderNumber());
        out.put("amountInr", order.getAmountInr());
        out.put("amountPaise", amountPaise);
        out.put("currency", "INR");
        out.put("gatewayOrderId", order.getGatewayOrderId());
        out.put("provider", cfg.getProvider());
        out.put("mode", cfg.getMode());
        out.put("keyId", cfg.getKeyId() != null ? cfg.getKeyId() : "");
        return out;
    }

    private void requireRazorpay(PaymentGatewayConfigEntity cfg) {
        if (!Boolean.TRUE.equals(cfg.getIsActive()) || !"RAZORPAY".equals(cfg.getProvider())
                || cfg.getKeyId() == null || cfg.getKeyId().isBlank()
                || cfg.getKeySecret() == null || cfg.getKeySecret().isBlank()) {
            throw new IllegalStateException("Configure an active Razorpay gateway before accepting payments");
        }
    }

    private String createRazorpayOrder(PaymentGatewayConfigEntity cfg, long amountPaise, String receipt) {
        String body = JSON.writeValueAsString(Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt));
        String orderId = razorpayRequest(cfg, "orders", body).path("id").asText();
        if (!orderId.matches("order_[A-Za-z0-9]+")) {
            throw new IllegalStateException("Razorpay response did not contain a valid order ID");
        }
        return orderId;
    }

    private JsonNode razorpayRequest(PaymentGatewayConfigEntity cfg, String path, String body) {
        String credentials = cfg.getKeyId() + ":" + cfg.getKeySecret();
        String auth = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("https://api.razorpay.com/v1/" + path))
                .timeout(Duration.ofSeconds(15)).header("Authorization", "Basic " + auth);
        if (body != null) {
            request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        }
        try {
            HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Razorpay request failed (HTTP " + response.statusCode() + ")");
            }
            return JSON.readTree(response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Razorpay request interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to reach Razorpay", ex);
        }
    }

    private JsonNode fetchGatewayRecord(PaymentGatewayConfigEntity cfg, String collection, String id, String prefix) {
        if (!id.matches(prefix + "[A-Za-z0-9]+")) {
            throw new IllegalArgumentException("Invalid Razorpay identifier");
        }
        return razorpayRequest(cfg, collection + "/" + id, null);
    }

    private void verifyCapturedPayment(JsonNode payment, String orderId, BigDecimal amountInr) {
        if (!orderId.equals(payment.path("order_id").asText())
                || !"captured".equals(payment.path("status").asText())
                || !"INR".equals(payment.path("currency").asText())
                || payment.path("amount").asLong(-1) != amountInr.movePointRight(2).longValueExact()) {
            throw new IllegalArgumentException("Razorpay payment is not captured for this order and amount");
        }
    }

    private void verifyCheckoutSignature(PaymentGatewayConfigEntity cfg, VerifyGatewayPaymentRequest req,
                                         String gatewayOrderId, BigDecimal amountInr) {
        requireRazorpay(cfg);
        if (!req.gatewayOrderId().equals(gatewayOrderId)) {
            throw new IllegalArgumentException("Razorpay order belongs to another checkout");
        }
        byte[] signed = (gatewayOrderId + "|" + req.gatewayPaymentId()).getBytes(StandardCharsets.UTF_8);
        if (!matchesSignature(signed, cfg.getKeySecret(), req.gatewaySignature())) {
            throw new AccessDeniedException("Invalid Razorpay checkout signature");
        }
        JsonNode payment = fetchGatewayRecord(cfg, "payments", req.gatewayPaymentId(), "pay_");
        verifyCapturedPayment(payment, req.gatewayOrderId(), amountInr);
    }

    @Transactional
    public PaymentEntity verifyExternalGatewayPayment(VerifyGatewayPaymentRequest req, AuthPrincipal principal) {
        ExternalOrderEntity order = orderRepository.findForUpdateByOrderNumber(req.orderNumber().trim())
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));
        if (!order.getUserId().equals(principal.userId())) {
            throw new AccessDeniedException("Order does not belong to this account");
        }
        verifyCheckoutSignature(getGatewayConfig(), req, order.getGatewayOrderId(), order.getAmountInr());
        return processExternalPaymentWebhook(new PaymentWebhookRequest(
                order.getOrderNumber(), req.gatewayPaymentId(), "SUCCESS"));
    }

    @Transactional
    public void handleRazorpayWebhook(byte[] body, String signature) {
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
        requireRazorpay(cfg);
        if (!matchesSignature(body, cfg.getWebhookSecret(), signature)) {
            throw new AccessDeniedException("Invalid Razorpay webhook signature");
        }
        JsonNode event = JSON.readTree(body);
        if (!"payment.captured".equals(event.path("event").asText())) return;

        JsonNode payment = event.path("payload").path("payment").path("entity");
        String orderId = payment.path("order_id").asText();
        String paymentId = payment.path("id").asText();
        if (!paymentId.matches("pay_[A-Za-z0-9]+")) {
            throw new IllegalArgumentException("Invalid Razorpay payment identifier");
        }
        Optional<ExternalOrderEntity> externalOrder = orderRepository.findForUpdateByGatewayOrderId(orderId);
        if (externalOrder.isPresent()) {
            verifyCapturedPayment(payment, orderId, externalOrder.get().getAmountInr());
            processExternalPaymentWebhook(new PaymentWebhookRequest(externalOrder.get().getOrderNumber(), paymentId, "SUCCESS"));
            return;
        }
        Optional<InstituteInvoiceEntity> invoice = invoiceRepository.findForUpdateByGatewayOrderId(orderId);
        if (invoice.isPresent()) {
            verifyCapturedPayment(payment, orderId, invoice.get().getAmountInr());
            recordInstitutePayment(invoice.get(), paymentId, cfg, null);
        }
    }

    @Transactional
    public Map<String, Object> initiateInstituteInvoiceCheckout(Long instituteId, String invoiceNumber, AuthPrincipal principal) {
        instituteOperationsService.getWorkspace(instituteId, principal);
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
        requireRazorpay(cfg);
        InstituteInvoiceEntity inv = invoiceRepository.findForUpdateByInvoiceNumber(invoiceNumber.trim())
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found: " + invoiceNumber));
        if (!inv.getInstituteId().equals(instituteId)) {
            throw new IllegalArgumentException("Invoice does not belong to institute " + instituteId);
        }
        if ("PAID".equalsIgnoreCase(inv.getStatus())) {
            throw new IllegalStateException("Invoice is already PAID");
        }

        long amountPaise = inv.getAmountInr().multiply(BigDecimal.valueOf(100)).longValue();
        String gatewayOrderId = inv.getGatewayOrderId();
        if (gatewayOrderId == null) {
            gatewayOrderId = createRazorpayOrder(cfg, amountPaise, inv.getInvoiceNumber());
            inv.setGatewayOrderId(gatewayOrderId);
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
        instituteOperationsService.getWorkspace(instituteId, principal);
        InstituteInvoiceEntity inv = invoiceRepository.findForUpdateByInvoiceNumber(invoiceNumber.trim())
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found"));
        if (!inv.getInstituteId().equals(instituteId)) {
            throw new AccessDeniedException("Invoice belongs to another institute");
        }
        PaymentGatewayConfigEntity cfg = getGatewayConfig();
        verifyCheckoutSignature(cfg, req, inv.getGatewayOrderId(), inv.getAmountInr());
        return recordInstitutePayment(inv, req.gatewayPaymentId(), cfg, principal);
    }

    private InstituteInvoiceEntity recordInstitutePayment(InstituteInvoiceEntity inv, String paymentId,
                                                          PaymentGatewayConfigEntity cfg, AuthPrincipal principal) {
        Optional<PaymentEntity> existing = paymentRepository.findByGatewayRef(paymentId);
        if (existing.isPresent()) {
            if (!inv.getId().equals(existing.get().getInvoiceId())) {
                throw new IllegalArgumentException("Payment already belongs to another record");
            }
            return inv;
        }
        if ("PAID".equals(inv.getStatus())) {
            throw new IllegalStateException("Invoice is already paid");
        }
        paymentRepository.save(PaymentEntity.builder()
                .payerType("INSTITUTE")
                .payerId(inv.getInstituteId())
                .invoiceId(inv.getId())
                .gatewayRef(paymentId)
                .amountInr(inv.getAmountInr())
                .status("SUCCESS")
                .build());

        inv.setStatus("PAID");
        InstituteInvoiceEntity saved = invoiceRepository.save(inv);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole(principal != null ? principal.role().name() : "SYSTEM")
                .actionType("INSTITUTE_INVOICE_PAID")
                .scope("Billing")
                .detail("Institute invoice " + inv.getInvoiceNumber() + " paid via " + cfg.getProvider())
                .build());
        return saved;
    }

    private boolean matchesSignature(byte[] payload, String secret, String signature) {
        if (secret == null || secret.isBlank() || signature == null || !signature.matches("[0-9a-fA-F]{64}")) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return MessageDigest.isEqual(mac.doFinal(payload), HexFormat.of().parseHex(signature));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC calculation failed", ex);
        }
    }
}
