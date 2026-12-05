package com.mahaveer.examination.service;

import com.mahaveer.examination.dto.AiCreditDtos.AccountSettings;
import com.mahaveer.examination.dto.AiCreditDtos.Balance;
import com.mahaveer.examination.dto.AiCreditDtos.Checkout;
import com.mahaveer.examination.dto.AiCreditDtos.Entry;
import com.mahaveer.examination.dto.AiCreditDtos.Grant;
import com.mahaveer.examination.dto.AiCreditDtos.Operation;
import com.mahaveer.examination.dto.AiCreditDtos.Pack;
import com.mahaveer.examination.dto.AiCreditDtos.PackRequest;
import com.mahaveer.examination.dto.AiCreditDtos.Purchase;
import com.mahaveer.examination.dto.AiCreditDtos.PurchaseStatus;
import com.mahaveer.examination.dto.AiCreditDtos.VerifyPurchase;
import com.mahaveer.examination.dto.AiDtos.GeneratedQuestionsResponse;
import com.mahaveer.examination.entity.PaymentGatewayConfigEntity;
import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.repository.PaymentGatewayConfigRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
@RequiredArgsConstructor
public class AiCreditService {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final int RESERVATION_MINUTES = 15;

    private record Account(boolean enabled, int rate, long balance, long held) {
        long spendable() { return Math.max(0, balance - held); }
    }

    private record StoredOperation(long institute, long user, String fingerprint, int credits, String state, String result) {
        Operation response(UUID id) {
            return new Operation(id, state, result == null ? null : JSON.readValue(result, GeneratedQuestionsResponse.class));
        }
    }

    private record StoredOrder(long instituteId, long createdBy, long pack, String packName, int credits,
                               long amountPaise, String state, String gatewayOrder, String mode, String keyId,
                               String payment, long refunded) {}
    private record Expiring(UUID id, long instituteId) {}

    private final JdbcTemplate jdbc;
    private final PaymentGatewayConfigRepository gatewayConfigs;
    private final InstituteOperationsService institutes;
    private final InstituteAiCommercialService commercial;
    private final PlatformTransactionManager transactions;

    @Value("${app.ai.managed-credits-enabled:false}")
    private boolean managedEnabled;

    @Value("${app.ai.managed-test-payments-enabled:false}")
    private boolean allowTestPayments;

    @Transactional(readOnly = true)
    public Balance balance(long instituteId, AuthPrincipal principal) {
        requireAccess(instituteId, principal);
        Account account = account(instituteId, false);
        List<Entry> history = jdbc.query("""
                SELECT id, entry_type, credits, note, recorded_at FROM ai_credit_ledger
                WHERE institute_id = ? ORDER BY id DESC LIMIT 50
                """, (row, index) -> new Entry(row.getLong(1), row.getString(2), row.getLong(3),
                row.getString(4), row.getTimestamp(5).toInstant()), instituteId);
        return new Balance(account.enabled(), managedEnabled && account.enabled(), account.rate(),
                account.balance(), account.held(), account.spendable(), Math.max(0, -account.balance()), history);
    }

    public boolean isSelected(long instituteId) {
        return managedEnabled && account(instituteId, false).enabled();
    }

    boolean isSelectedForUpdate(long instituteId) {
        return account(instituteId, true).enabled();
    }

    @Transactional
    public void configure(long instituteId, AccountSettings settings, AuthPrincipal principal) {
        InstituteAiPilotService.requirePlatformAdmin(principal);
        requireAccess(instituteId, principal);
        commercial.lockInstitute(instituteId);
        if (settings.enabled() && jdbc.query("""
                SELECT enabled FROM institute_ai_connections WHERE institute_id = ? FOR UPDATE
                """, (row, index) -> row.getBoolean(1), instituteId).stream().findFirst().orElse(false)) {
            throw new IllegalStateException("Disable institute-owned Google billing before enabling managed credits");
        }
        jdbc.update("""
                INSERT INTO ai_managed_accounts (institute_id, enabled, credits_per_question) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE enabled = ?, credits_per_question = ?
                """, instituteId, settings.enabled(), settings.creditsPerQuestion(), settings.enabled(), settings.creditsPerQuestion());
    }

    @Transactional
    public void grant(long instituteId, Grant grant, AuthPrincipal principal) {
        InstituteAiPilotService.requirePlatformAdmin(principal);
        requireAccess(instituteId, principal);
        Account account = account(instituteId, true);
        if (!account.enabled()) throw new IllegalStateException("Enable managed credits before granting credits");
        String key = "grant:" + grant.requestId();
        if (eventExists(instituteId, key)) return;
        changeBalance(instituteId, key, "GRANT", grant.credits(), grant.reason().strip(), principal.userId());
    }

    public List<Pack> packs(long instituteId, AuthPrincipal principal) {
        requireAccess(instituteId, principal);
        if (principal.role() == RoleType.PLATFORM_ADMIN) {
            return jdbc.query("""
                    SELECT id, name, credits, price_paise, active FROM ai_credit_packs ORDER BY id DESC
                    """, (row, index) -> new Pack(row.getLong(1), row.getString(2), row.getInt(3),
                    row.getLong(4), row.getBoolean(5)));
        }
        if (!managedEnabled || !isSelected(instituteId)) return List.of();
        return jdbc.query("""
                SELECT id, name, credits, price_paise, active FROM ai_credit_packs WHERE active = TRUE ORDER BY id
                """, (row, index) -> new Pack(row.getLong(1), row.getString(2), row.getInt(3),
                row.getLong(4), row.getBoolean(5)));
    }

    public void createPack(PackRequest request, AuthPrincipal principal) {
        InstituteAiPilotService.requirePlatformAdmin(principal);
        jdbc.update("INSERT INTO ai_credit_packs (name, credits, price_paise) VALUES (?, ?, ?)",
                request.name().strip(), request.credits(), request.pricePaise());
    }

    public void archivePack(long packId, AuthPrincipal principal) {
        InstituteAiPilotService.requirePlatformAdmin(principal);
        jdbc.update("UPDATE ai_credit_packs SET active = FALSE WHERE id = ?", packId);
    }

    @Transactional
    public Checkout purchase(long instituteId, Purchase purchase, AuthPrincipal principal) {
        requireInstituteAdmin(instituteId, principal);
        commercial.lockInstitute(instituteId);
        requireAvailable(account(instituteId, true));
        Optional<StoredOrder> previous = orderByRequest(purchase.requestId(), true);
        if (previous.isPresent()) {
            StoredOrder order = previous.get();
            if (order.instituteId() != instituteId || order.pack() != purchase.packId()) throw new IllegalStateException("Purchase reference already used");
            return checkout(order, purchase.requestId());
        }
        UUID pending = jdbc.query("""
                SELECT request_id FROM ai_credit_orders WHERE institute_id = ? AND pack_id = ? AND state = 'PENDING'
                  AND created_at > ? ORDER BY created_at DESC LIMIT 1 FOR UPDATE
                """, (row, index) -> UUID.fromString(row.getString(1)), instituteId, purchase.packId(),
                Timestamp.from(Instant.now().minus(1, ChronoUnit.HOURS))).stream().findFirst().orElse(null);
        if (pending != null) return checkout(orderByRequest(pending, true).orElseThrow(), pending);
        Pack pack = jdbc.query("""
                SELECT id, name, credits, price_paise, active FROM ai_credit_packs WHERE id = ? AND active = TRUE FOR UPDATE
                """, (row, index) -> new Pack(row.getLong(1), row.getString(2), row.getInt(3),
                row.getLong(4), row.getBoolean(5)), purchase.packId()).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("This credit pack is no longer available"));
        PaymentGatewayConfigEntity config = gatewayConfig();
        requireRazorpay(config);
        String requestId = purchase.requestId().toString();
        jdbc.update("""
                INSERT INTO ai_credit_orders (request_id, institute_id, created_by, pack_id, pack_name, credits,
                    price_paise, state, gateway_mode, gateway_key_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)
                """, requestId, instituteId, principal.userId(), pack.id(), pack.name(), pack.credits(),
                pack.pricePaise(), config.getMode(), config.getKeyId(), Timestamp.from(Instant.now()));
        String orderId = createRazorpayOrder(config, pack.pricePaise(), "AI-" + requestId);
        jdbc.update("UPDATE ai_credit_orders SET gateway_order_id = ? WHERE request_id = ?", orderId, requestId);
        return new Checkout(purchase.requestId(), pack.pricePaise(), "INR", orderId, config.getProvider(),
                config.getMode(), config.getKeyId(), pack.name(), pack.credits());
    }

    @Transactional
    public PurchaseStatus verifyPurchase(long instituteId, UUID requestId, VerifyPurchase request, AuthPrincipal principal) {
        requireInstituteAdmin(instituteId, principal);
        StoredOrder order = orderByRequest(requestId, true).orElseThrow(() -> new IllegalArgumentException("AI credit order not found"));
        if (order.instituteId() != instituteId) throw new AccessDeniedException("Purchase does not belong to this institute");
        if ("PAID".equals(order.state())) return purchaseStatus(requestId, order);
        PaymentGatewayConfigEntity config = gatewayConfig();
        requireRazorpay(config);
        if (!Objects.equals(order.mode(), config.getMode())) throw new IllegalStateException("Payment mode changed; start a new checkout");
        if (!Objects.equals(order.keyId(), config.getKeyId())) throw new IllegalStateException("Gateway settings changed; contact platform support");
        verifyPayment(config, order, request);
        jdbc.update("UPDATE ai_credit_orders SET payment_id = ?, state = 'PAID' WHERE request_id = ?",
                request.gatewayPaymentId(), requestId.toString());
        changeBalance(instituteId, "purchase:" + requestId, "PURCHASE", order.credits(), order.packName(), null);
        return new PurchaseStatus(requestId, "PAID", order.packName(), order.credits(), order.amountPaise());
    }

    @Transactional
    public void handleWebhook(byte[] body, String signature, String eventId) {
        PaymentGatewayConfigEntity config = gatewayConfig();
        if (config.getWebhookSecret() == null || config.getWebhookSecret().isBlank()
                || !matchesSignature(body, config.getWebhookSecret(), signature)) {
            throw new AccessDeniedException("Invalid AI credit payment webhook signature");
        }
        if (eventId == null || !eventId.matches("[A-Za-z0-9_-]{1,120}")) {
            throw new IllegalArgumentException("Missing or invalid Razorpay event ID");
        }
        final JsonNode root;
        try { root = JSON.readTree(body); }
        catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid Razorpay event payload", ex); }
        String type = root.path("event").asText();
        if ("payment.captured".equals(type)) {
            JsonNode entity = root.path("payload").path("payment").path("entity");
            String paymentId = entity.path("id").asText();
            String gatewayOrderId = entity.path("order_id").asText();
            Optional<StoredOrder> matching = orderByGatewayOrder(gatewayOrderId, true);
            if (matching.isEmpty()) return;
            if (jdbc.update("INSERT IGNORE INTO ai_credit_gateway_events (event_id, processed_at) VALUES (?, ?)",
                    eventId, Timestamp.from(Instant.now())) == 0) return;
            StoredOrder order = matching.get();
            verifyWebhookPayment(config, order, paymentId);
            applyCapturedPayment(order, paymentId);
            return;
        }
        if ("refund.processed".equals(type)) {
            JsonNode entity = root.path("payload").path("refund").path("entity");
            String refundId = entity.path("id").asText();
            String paymentId = entity.path("payment_id").asText();
            long amountPaise = entity.path("amount").asLong(-1);
            Optional<StoredOrder> matching = orderByPayment(paymentId, true);
            if (matching.isEmpty()) return;
            StoredOrder order = matching.get();
            if (!refundId.matches("rfnd_[A-Za-z0-9]+") || amountPaise <= 0) throw new IllegalArgumentException("Invalid Razorpay refund event");
            if (jdbc.update("INSERT IGNORE INTO ai_credit_gateway_events (event_id, processed_at) VALUES (?, ?)",
                    eventId, Timestamp.from(Instant.now())) == 0) return;
            long next = Math.addExact(order.refunded(), amountPaise);
            if (next > order.amountPaise()) throw new IllegalArgumentException("Refund amount exceeds the AI credit order amount");
            jdbc.update("UPDATE ai_credit_orders SET refunded_paise = ? WHERE request_id = ?", next,
                    orderRequest(paymentId));
            BigInteger paid = BigInteger.valueOf(order.amountPaise());
            BigInteger credits = BigInteger.valueOf(order.credits());
            long revoke = credits.multiply(BigInteger.valueOf(next)).divide(paid).longValueExact()
                    - credits.multiply(BigInteger.valueOf(order.refunded())).divide(paid).longValueExact();
            changeBalance(order.instituteId(), "refund:" + refundId, "REFUND", -revoke, order.packName(), null);
        }
    }

    private void applyCapturedPayment(StoredOrder order, String paymentId) {
        if ("PAID".equals(order.state())) {
            if (!Objects.equals(order.payment(), paymentId)) throw new IllegalStateException("AI credit order has a different captured payment");
            return;
        }
        jdbc.update("UPDATE ai_credit_orders SET payment_id = ?, state = 'PAID' WHERE gateway_order_id = ? AND state = 'PENDING'",
                paymentId, order.gatewayOrder());
        changeBalance(order.instituteId(), "purchase:" + order.gatewayOrder(), "PURCHASE", order.credits(), order.packName(), null);
    }

    private void verifyWebhookPayment(PaymentGatewayConfigEntity config, StoredOrder order, String paymentId) {
        if (!paymentId.matches("pay_[A-Za-z0-9]+")) throw new IllegalArgumentException("Invalid Razorpay payment ID");
        JsonNode payment = razorpay(config, "payments/" + paymentId, null);
        if (!order.gatewayOrder().equals(payment.path("order_id").asText()) || !"captured".equals(payment.path("status").asText())
                || !"INR".equals(payment.path("currency").asText()) || payment.path("amount").asLong(-1) != order.amountPaise())
            throw new IllegalArgumentException("Captured Razorpay payment does not match this AI credit order");
    }

    private boolean matchesSignature(byte[] body, String secret, String signature) {
        if (signature == null || !signature.matches("[0-9a-fA-F]{64}")) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(signature));
        } catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException("Unable to verify Razorpay event", ex); }
    }

    private Checkout checkout(StoredOrder order, UUID requestId) {
        if ("PAID".equals(order.state())) throw new IllegalStateException("This credit pack was already purchased");
        if (order.gatewayOrder() == null || order.mode() == null) throw new IllegalStateException("Payment order is still being prepared");
        PaymentGatewayConfigEntity config = gatewayConfig();
        requireRazorpay(config);
        if (!Objects.equals(order.mode(), config.getMode())) throw new IllegalStateException("Payment mode changed; start a new checkout");
        if (!Objects.equals(order.keyId(), config.getKeyId())) throw new IllegalStateException("Gateway settings changed; contact platform support");
        return new Checkout(requestId, order.amountPaise(), "INR", order.gatewayOrder(), config.getProvider(),
                order.mode(), order.keyId(), order.packName(), order.credits());
    }

    private PurchaseStatus purchaseStatus(UUID requestId, StoredOrder order) {
        return new PurchaseStatus(requestId, order.state(), order.packName(), order.credits(), order.amountPaise());
    }

    private PaymentGatewayConfigEntity gatewayConfig() {
        return gatewayConfigs.findFirstByOrderByIdAsc().orElseThrow(() -> new IllegalStateException("Configure Razorpay before selling AI credit packs"));
    }

    private void requireRazorpay(PaymentGatewayConfigEntity config) {
        if (!Boolean.TRUE.equals(config.getIsActive()) || !"RAZORPAY".equals(config.getProvider())
                || config.getKeyId() == null || config.getKeyId().isBlank()
                || config.getKeySecret() == null || config.getKeySecret().isBlank()) {
            throw new IllegalStateException("Configure an active Razorpay gateway before accepting AI credit payments");
        }
        requirePaymentMode(config.getMode());
    }

    private String createRazorpayOrder(PaymentGatewayConfigEntity config, long amountPaise, String receipt) {
        String body = JSON.writeValueAsString(java.util.Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt));
        String orderId = razorpay(config, "orders", body).path("id").asText();
        if (!orderId.matches("order_[A-Za-z0-9]+")) throw new IllegalStateException("Invalid Razorpay order response");
        return orderId;
    }

    private void verifyPayment(PaymentGatewayConfigEntity config, StoredOrder order, VerifyPurchase request) {
        if (!request.gatewayPaymentId().matches("pay_[A-Za-z0-9]+") || !request.gatewaySignature().matches("[0-9a-fA-F]{64}"))
            throw new IllegalArgumentException("Invalid Razorpay payment details");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(config.getKeySecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal((order.gatewayOrder() + "|" + request.gatewayPaymentId()).getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(expected, HexFormat.of().parseHex(request.gatewaySignature()))) throw new AccessDeniedException("Invalid Razorpay signature");
        } catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException("Unable to verify Razorpay signature", ex); }
        JsonNode payment = razorpay(config, "payments/" + request.gatewayPaymentId(), null);
        if (!order.gatewayOrder().equals(payment.path("order_id").asText()) || !"captured".equals(payment.path("status").asText())
                || !"INR".equals(payment.path("currency").asText()) || payment.path("amount").asLong(-1) != order.amountPaise())
            throw new IllegalArgumentException("Razorpay payment is not captured for this credit pack and amount");
    }

    private JsonNode razorpay(PaymentGatewayConfigEntity config, String path, String body) {
        String credentials = Base64.getEncoder().encodeToString((config.getKeyId() + ":" + config.getKeySecret()).getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("https://api.razorpay.com/v1/" + path))
                .timeout(Duration.ofSeconds(15)).header("Authorization", "Basic " + credentials);
        if (body != null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        else request.GET();
        try {
            HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) throw new IllegalStateException("Razorpay request failed (HTTP " + response.statusCode() + ")");
            return JSON.readTree(response.body());
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new IllegalStateException("Razorpay request interrupted", ex); }
        catch (IOException ex) { throw new IllegalStateException("Unable to reach Razorpay", ex); }
    }

    @Transactional
    public void reserve(long instituteId, AuthPrincipal principal, UUID requestId, String fingerprint, int questionCount) {
        requireInstituteAdmin(instituteId, principal);
        Account account = account(instituteId, true);
        requireAvailable(account);
        if (operation(requestId, true).isPresent()) throw new IllegalStateException("Request already submitted. Check its status.");
        int credits = Math.multiplyExact(account.rate(), questionCount);
        if (account.spendable() < credits) throw new IllegalStateException("Insufficient AI credits for this request");
        jdbc.update("""
                INSERT INTO ai_credit_operations (request_id, institute_id, user_id, request_fingerprint, credits, state, created_at)
                VALUES (?, ?, ?, ?, ?, 'RESERVED', ?)
                """, requestId.toString(), instituteId, principal.userId(), fingerprint, credits, Timestamp.from(Instant.now()));
        jdbc.update("UPDATE ai_managed_accounts SET held = held + ? WHERE institute_id = ?", credits, instituteId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void complete(long instituteId, UUID requestId, GeneratedQuestionsResponse result) {
        Account account = account(instituteId, true);
        StoredOperation op = operation(requestId, true).orElseThrow();
        if (op.institute() != instituteId || !"RESERVED".equals(op.state()) || account.balance() < op.credits()) {
            throw new IllegalStateException("AI credit reservation is no longer available");
        }
        jdbc.update("""
                UPDATE ai_credit_operations SET state = 'COMPLETED', result_json = ? WHERE request_id = ?
                """, JSON.writeValueAsString(result), requestId.toString());
        jdbc.update("UPDATE ai_managed_accounts SET held = held - ? WHERE institute_id = ?", op.credits(), instituteId);
        changeBalance(instituteId, "use:" + requestId, "USAGE", -op.credits(), "AI draft generation", op.user());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(long instituteId, UUID requestId) {
        account(instituteId, true);
        StoredOperation op = operation(requestId, true).orElseThrow();
        if (op.institute() != instituteId || !"RESERVED".equals(op.state())) return;
        jdbc.update("UPDATE ai_credit_operations SET state = 'RELEASED' WHERE request_id = ?", requestId.toString());
        jdbc.update("UPDATE ai_managed_accounts SET held = held - ? WHERE institute_id = ?", op.credits(), instituteId);
    }

    public Optional<Operation> status(long instituteId, AuthPrincipal principal, UUID requestId, String fingerprint) {
        requireInstituteAdmin(instituteId, principal);
        return operation(requestId, false).map(op -> {
            if (op.institute() != instituteId || op.user() != principal.userId()) {
                throw new AccessDeniedException("AI request belongs to another account");
            }
            if (fingerprint != null && !op.fingerprint().equals(fingerprint)) {
                throw new IllegalStateException("AI request reference already used with different settings");
            }
            return op.response(requestId);
        });
    }

    @Scheduled(fixedDelay = 60000)
    public void recoverExpiredReservations() {
        Timestamp cutoff = Timestamp.from(Instant.now().minus(RESERVATION_MINUTES, ChronoUnit.MINUTES));
        List<Expiring> expired = jdbc.query("""
                SELECT request_id, institute_id FROM ai_credit_operations WHERE state = 'RESERVED' AND created_at < ?
                ORDER BY created_at LIMIT 100
                """, (row, index) -> new Expiring(UUID.fromString(row.getString(1)), row.getLong(2)), cutoff);
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        for (Expiring item : expired) {
            transaction.executeWithoutResult(status -> release(item.instituteId(), item.id()));
        }
    }

    private Optional<StoredOperation> operation(UUID requestId, boolean lock) {
        return jdbc.query("""
                SELECT institute_id, user_id, request_fingerprint, credits, state, result_json
                FROM ai_credit_operations WHERE request_id = ?
                """ + (lock ? " FOR UPDATE" : ""), (row, index) -> new StoredOperation(row.getLong(1), row.getLong(2), row.getString(3),
                row.getInt(4), row.getString(5), row.getString(6)), requestId.toString()).stream().findFirst();
    }

    private Account account(long instituteId, boolean lock) {
        String sql = """
                SELECT enabled, credits_per_question, balance, held FROM ai_managed_accounts WHERE institute_id = ?
                """ + (lock ? " FOR UPDATE" : "");
        return jdbc.query(sql, (row, index) -> new Account(row.getBoolean(1), row.getInt(2),
                row.getLong(3), row.getLong(4)), instituteId).stream().findFirst().orElse(new Account(false, 0, 0, 0));
    }

    private Optional<StoredOrder> orderByRequest(UUID requestId, boolean lock) {
        return queryOrder("request_id", requestId.toString(), lock);
    }

    private Optional<StoredOrder> orderByGatewayOrder(String gatewayOrderId, boolean lock) {
        return queryOrder("gateway_order_id", gatewayOrderId, lock);
    }

    private Optional<StoredOrder> orderByPayment(String paymentId, boolean lock) {
        return queryOrder("payment_id", paymentId, lock);
    }

    private Optional<StoredOrder> queryOrder(String column, String value, boolean lock) {
        return jdbc.query("""
                SELECT institute_id, created_by, pack_id, pack_name, credits, price_paise, state,
                       gateway_order_id, gateway_mode, gateway_key_id, payment_id, refunded_paise
                FROM ai_credit_orders WHERE """ + column + " = ?" + (lock ? " FOR UPDATE" : ""),
                (row, index) -> new StoredOrder(row.getLong(1), row.getLong(2), row.getLong(3), row.getString(4),
                        row.getInt(5), row.getLong(6), row.getString(7), row.getString(8), row.getString(9),
                        row.getString(10), row.getString(11), row.getLong(12)), value).stream().findFirst();
    }

    private String orderRequest(String paymentId) {
        return jdbc.queryForObject("SELECT request_id FROM ai_credit_orders WHERE payment_id = ?", String.class, paymentId);
    }

    private boolean eventExists(long instituteId, String key) {
        return !jdbc.query("""
                SELECT id FROM ai_credit_ledger WHERE institute_id = ? AND event_key = ? FOR UPDATE
                """, (row, index) -> row.getLong(1), instituteId, key).isEmpty();
    }

    private void changeBalance(long instituteId, String key, String type, long credits, String note, Long actor) {
        ledger(instituteId, key, type, credits, note, actor);
        jdbc.update("UPDATE ai_managed_accounts SET balance = balance + ? WHERE institute_id = ?", credits, instituteId);
    }

    private void ledger(long instituteId, String key, String type, long credits, String note, Long actor) {
        jdbc.update("""
                INSERT INTO ai_credit_ledger (institute_id, event_key, entry_type, credits, note, actor_user_id, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, instituteId, key, type, credits, note, actor, Timestamp.from(Instant.now()));
    }

    private void requireAvailable(Account account) {
        if (!managedEnabled || !account.enabled()) throw new AccessDeniedException("Managed AI credits are unavailable");
    }

    private void requirePaymentMode(String mode) {
        if (!"LIVE".equals(mode) && !(allowTestPayments && "TEST".equals(mode))) {
            throw new IllegalStateException("AI credit purchases require a live payment gateway");
        }
    }

    private void requireInstituteAdmin(long instituteId, AuthPrincipal principal) {
        if (principal.role() != RoleType.INSTITUTE_ADMIN) throw new AccessDeniedException("Institute administrator required");
        requireAccess(instituteId, principal);
    }

    private void requireAccess(long instituteId, AuthPrincipal principal) {
        if (principal.role() != RoleType.PLATFORM_ADMIN && principal.role() != RoleType.INSTITUTE_ADMIN) {
            throw new AccessDeniedException("Administrator required");
        }
        institutes.requireActiveInstituteAccess(instituteId, principal);
    }
}
