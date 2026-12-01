package com.mahaveer.examination;

import com.mahaveer.examination.entity.PaymentGatewayConfigEntity;
import com.mahaveer.examination.repository.ExternalOrderRepository;
import com.mahaveer.examination.repository.InstituteInvoiceRepository;
import com.mahaveer.examination.repository.PaymentGatewayConfigRepository;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class Phase3To8IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ExternalOrderRepository orderRepository;

    @Autowired
    private PaymentGatewayConfigRepository gatewayConfigRepository;

    @Autowired
    private InstituteInvoiceRepository invoiceRepository;

    @Test
    void fullEndToEndEntitlementsBillingBulkImportAndExamScoring() throws Exception {
        // 1. Login as seeded Platform Super Admin
        String adminToken = login("admin@mahaveeredutech.in", "Admin@2026");

        // 2. Register & approve Institute A (Sankalp) and Institute B (Other)
        String instAId = registerInstitute("Sankalp Academy", "inst-a@sankalp.in");
        String instBId = registerInstitute("Other Academy", "inst-b@other.in");
        mockMvc.perform(post("/api/v1/admin/institutes/" + instAId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/institutes/" + instBId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        String instAToken = login("inst-a@sankalp.in", "Pass@123");
        String instBToken = login("inst-b@other.in", "Pass@123");

        mockMvc.perform(get("/api/v1/institutes/" + instAId)
                        .header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.institute.name").value("Sankalp Academy"))
                .andExpect(jsonPath("$.branches[0]").value("Main"));
        mockMvc.perform(get("/api/v1/institutes/" + instAId)
                        .header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isForbidden());

        // 3. SEC-01: Institute B cannot view Institute A's batches
        mockMvc.perform(get("/api/v1/institutes/" + instAId + "/batches")
                        .header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isForbidden());

        // 4. Institute A creates a batch
        MvcResult batchRes = mockMvc.perform(post("/api/v1/institutes/" + instAId + "/batches")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"NEET Gold 2027\",\"targetExamCode\":\"NEET\",\"academicYear\":\"2026-27\",\"seatCap\":120}"))
                .andExpect(status().isCreated())
                .andReturn();
        String batchId = batchRes.getResponse().getContentAsString().split("\"id\":")[1].split(",")[0];

        // 5. Register an external student first (MOVE-01 / REG-03)
        String extToken = registerExternalStudent("Priya Deshmukh", "priya.ext@student.in");

        // 6. REG-03: Bulk import (1 new + 1 linked external + 2 invalid rows)
        String bulkPayload = """
                [
                  {"fullName":"Amit Joshi","email":"amit.j@student.in","password":"Pass@123","phone":"+919911001100","academicYear":"2026-27","batchId":%s},
                  {"fullName":"Priya Deshmukh","email":"priya.ext@student.in","phone":"+919911001101","academicYear":"2026-27","batchId":%s},
                  {"fullName":"","email":"bad-row","phone":"","academicYear":"2026-27","batchId":%s},
                  {"fullName":"Missing Password","email":"missing-password@student.in","academicYear":"2026-27","batchId":%s}
                ]
                """.formatted(batchId, batchId, batchId, batchId);

        mockMvc.perform(post("/api/v1/institutes/" + instAId + "/students/bulk-import")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bulkPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(2))
                .andExpect(jsonPath("$.linkedExistingCount").value(1))
                .andExpect(jsonPath("$.skippedCount").value(2))
                .andExpect(jsonPath("$.errors.length()").value(2));

        mockMvc.perform(post("/api/v1/subjects").header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Physics\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/subjects").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Physics\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(patch("/api/v1/institutes/" + instAId + "/profile")
                        .header("Authorization", "Bearer " + instBToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sankalp Academy\",\"city\":\"Mumbai\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/institutes/" + instAId + "/profile")
                        .header("Authorization", "Bearer " + instAToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sankalp Academy\",\"city\":\"Mumbai\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.institute.city").value("Mumbai"));

        // 7. Create a Question & Publish it
        String qPayload = """
                {
                  "code": "PHY-E2E-001",
                  "subjectName": "Physics",
                  "classLevel": "Class 11",
                  "chapter": "Laws of Motion",
                  "topic": "Second Law",
                  "difficulty": "Medium",
                  "isPyq": true,
                  "pyqTag": "NEET 2023",
                  "stem": "Find acceleration when $F = 20\\\\text{ N}$ and $m = 4\\\\text{ kg}$.",
                  "options": {"A":"2 m/s^2","B":"5 m/s^2","C":"10 m/s^2","D":"80 m/s^2"},
                  "correctOption": "B",
                  "explanation": "$a = F/m = 20/4 = 5$."
                }
                """;
        MvcResult qRes = mockMvc.perform(post("/api/v1/questions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload))
                .andExpect(status().isCreated())
                .andReturn();
        String qId = qRes.getResponse().getContentAsString().split("\"id\":")[1].split(",")[0];

        mockMvc.perform(patch("/api/v1/questions/" + qId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qaStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qaStatus").value("PUBLISHED"));

        // 8. Create an EXTERNAL_PAID test and an INSTITUTE_ASSIGNED test
        MvcResult paidTestRes = mockMvc.perform(post("/api/v1/tests")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"NEET Paid Mock\",\"examCode\":\"NEET\",\"category\":\"Full Mock\",\"durationMinutes\":30,\"correctMarks\":4,\"incorrectMarks\":-1,\"accessScope\":\"EXTERNAL_PAID\",\"priceInr\":149,\"attemptLimit\":3,\"questionIds\":[" + qId + "]}"))
                .andExpect(status().isCreated())
                .andReturn();
        String paidTestId = paidTestRes.getResponse().getContentAsString().split("\"id\":")[1].split(",")[0];

        MvcResult instTestRes = mockMvc.perform(post("/api/v1/tests")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Sankalp Batch Test\",\"examCode\":\"NEET\",\"category\":\"Batch Test\",\"durationMinutes\":20,\"accessScope\":\"INSTITUTE_ASSIGNED\",\"ownerInstituteId\":" + instAId + ",\"questionIds\":[" + qId + "]}"))
                .andExpect(status().isCreated())
                .andReturn();
        String instTestId = instTestRes.getResponse().getContentAsString().split("\"id\":")[1].split(",")[0];

        String assignment = "{\"testId\":" + instTestId + ",\"batchId\":" + batchId + "}";
        mockMvc.perform(post("/api/v1/institutes/" + instAId + "/assignments")
                        .header("Authorization", "Bearer " + instBToken)
                        .contentType(MediaType.APPLICATION_JSON).content(assignment))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/institutes/" + instAId + "/assignments")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content(assignment))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/questions").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/questions/practice").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        var practiceResponse = mockMvc.perform(post("/api/v1/questions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload.replace("PHY-E2E-001", "PHY-PRACTICE-001")
                                .replace("\"isPyq\": true,", "\"isPyq\": true, \"practiceOnly\": true,")))
                .andExpect(status().isCreated()).andReturn();
        long practiceId = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(practiceResponse.getResponse().getContentAsString()).path("id").asLong();
        mockMvc.perform(patch("/api/v1/questions/" + practiceId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qaStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/questions/practice").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].correctOption").value("B"));
        mockMvc.perform(post("/api/v1/tests")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Invalid Test","examCode":"NEET","category":"Mock","durationMinutes":30,
                                "accessScope":"FREE_DEMO","questionIds":[%d]}
                                """.formatted(practiceId)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/tests").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.title == 'Sankalp Batch Test')]").isEmpty())
                .andExpect(jsonPath("$[?(@.title == 'NEET Paid Mock')]").isNotEmpty());
        mockMvc.perform(get("/api/v1/tests").header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.title == 'Sankalp Batch Test')]").isEmpty());
        mockMvc.perform(get("/api/v1/tests").header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.title == 'Sankalp Batch Test')]").isNotEmpty());

        var facultyResult = mockMvc.perform(post("/api/v1/institutes/" + instAId + "/faculty")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"fullName":"Assigned Teacher","email":"assigned.teacher@sankalp.in","password":"Teacher@2026"}
                                """))
                .andExpect(status().isCreated()).andReturn();
        long teacherId = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(facultyResult.getResponse().getContentAsString()).path("userId").asLong();
        String teacherToken = login("assigned.teacher@sankalp.in", "Teacher@2026");
        String batchRoute = "/api/v1/institutes/" + instAId + "/batches";
        mockMvc.perform(get(batchRoute).header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(post("/api/v1/institutes/" + instAId + "/assignments")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON).content(assignment))
                .andExpect(status().isForbidden());
        String assignTeacher = "{\"teacherUserId\":" + teacherId + "}";
        mockMvc.perform(patch(batchRoute + "/" + batchId + "/teacher")
                        .header("Authorization", "Bearer " + instBToken)
                        .contentType(MediaType.APPLICATION_JSON).content(assignTeacher))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(batchRoute + "/" + batchId + "/teacher")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content(assignTeacher))
                .andExpect(status().isOk());
        mockMvc.perform(get(batchRoute).header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(post(batchRoute).header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Another Batch\",\"targetExamCode\":\"NEET\",\"academicYear\":\"2026-27\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/auth/me").header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fullName\":\"Updated Teacher\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Updated Teacher"));
        mockMvc.perform(post("/api/v1/auth/me/password").header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Teacher@2026\",\"newPassword\":\"Updated@2026\"}"))
                .andExpect(status().isNoContent());
        login("assigned.teacher@sankalp.in", "Updated@2026");

        // 9. ACCESS-02 & ACCESS-03: Unpaid external student blocked from both
        mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/exams/tests/" + instTestId + "/start")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());

        // 10. PAY-01 & PAY-02: Order + Failed webhook (no access) + Success webhook + Duplicate webhook (idempotent)
        mockMvc.perform(post("/api/v1/exams")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"NEET","name":"NEET","category":"Entrance","subjects":["Physics"]}
                                """))
                .andExpect(status().isCreated());
        String plan = """
                {"title":"NEET Test Series","productType":"TEST_SERIES","examCode":"NEET","priceInr":149,"validityDays":30}
                """;
        mockMvc.perform(post("/api/v1/billing/external/products")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON).content(plan))
                .andExpect(status().isForbidden());
        var productResult = mockMvc.perform(post("/api/v1/billing/external/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(plan))
                .andExpect(status().isCreated()).andReturn();
        long productId = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(productResult.getResponse().getContentAsString()).path("id").asLong();

        MvcResult ord1 = mockMvc.perform(post("/api/v1/billing/external/orders")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        String ordNum1 = ord1.getResponse().getContentAsString().split("\"orderNumber\":\"")[1].split("\"")[0];

        // Public payment requests cannot change order state without gateway verification.
        mockMvc.perform(post("/api/v1/billing/webhooks/payment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/billing/webhooks/payment")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());

        String webhookSecret = "integration-test-webhook-secret";
        var gateway = gatewayConfigRepository.save(PaymentGatewayConfigEntity.builder()
                .provider("RAZORPAY").mode("TEST").isActive(true)
                .keyId("integration-test-key").keySecret("integration-test-secret")
                .webhookSecret(webhookSecret).build());
        var order = orderRepository.findByOrderNumber(ordNum1).orElseThrow();
        order.setGatewayOrderId("order_IntegrationTest");
        orderRepository.save(order);
        String event = """
                {"event":"payment.captured","payload":{"payment":{"entity":{
                  "id":"pay_IntegrationTest","order_id":"order_IntegrationTest",
                  "status":"captured","currency":"INR","amount":%d
                }}}}
                """;
        long amount = order.getAmountInr().movePointRight(2).longValueExact();
        String captured = event.formatted(amount);
        mockMvc.perform(post("/api/v1/billing/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON).content(captured))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/billing/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON).content(event.formatted(amount + 1))
                        .header("X-Razorpay-Signature", sign(captured, webhookSecret)))
                .andExpect(status().isForbidden());
        for (int replay = 0; replay < 2; replay++) {
            mockMvc.perform(post("/api/v1/billing/webhooks/razorpay")
                            .contentType(MediaType.APPLICATION_JSON).content(captured)
                            .header("X-Razorpay-Signature", sign(captured, webhookSecret)))
                    .andExpect(status().isNoContent());
        }

        jdbc.update("""
                insert into exam_entitlements (user_id, source_type, source_id, test_id, exam_code, attempt_limit, status, valid_until)
                select user_id, 'EXTERNAL_ORDER', id, ?, 'NEET', 1, 'ACTIVE', ?
                from external_orders where order_number = ?
                """, Long.parseLong(paidTestId), java.sql.Timestamp.from(Instant.now().minusSeconds(60)), ordNum1);
        mockMvc.perform(get("/api/v1/billing/external/entitlements/me")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // 11. Start & Submit paid exam -> server-side scoring (+4)
        MvcResult startRes = mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andReturn();
        String attemptId = startRes.getResponse().getContentAsString().split("\"attemptId\":")[1].split(",")[0];

        mockMvc.perform(post("/api/v1/exams/attempts/" + attemptId + "/submit")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"questionId\":" + qId + ",\"selectedOption\":\"B\",\"paletteState\":\"ANSWERED\",\"timeSpentSec\":45}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(4.0))
                .andExpect(jsonPath("$.correctCount").value(1));

        mockMvc.perform(get("/api/v1/exams/attempts/me").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].records[0].review.correctOption").value("B"));

        var expiring = mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.questions[0].correctOption").doesNotExist())
                .andReturn();
        long expiredId = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(expiring.getResponse().getContentAsString()).path("attemptId").asLong();
        jdbc.update("update test_attempts set expires_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)), expiredId);
        mockMvc.perform(post("/api/v1/exams/attempts/" + expiredId + "/submit")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"questionId\":" + qId + ",\"selectedOption\":\"B\"}]}"))
                .andExpect(status().isConflict());

        var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var concurrentStart = (java.util.concurrent.Callable<Integer>) () -> mockMvc
                    .perform(post("/api/v1/exams/tests/" + paidTestId + "/start")
                            .header("Authorization", "Bearer " + extToken))
                    .andReturn().getResponse().getStatus();
            var results = workers.invokeAll(java.util.List.of(concurrentStart, concurrentStart));
            org.junit.jupiter.api.Assertions.assertEquals(java.util.Set.of(200, 403),
                    java.util.Set.copyOf(java.util.List.of(results.get(0).get(), results.get(1).get())));
        } finally {
            workers.shutdownNow();
        }

        // 12. BILL-01: Institute per-student invoice snapshot (2 active students * 300 = 600)
        MvcResult invoiceResult = mockMvc.perform(post("/api/v1/billing/institutes/" + instAId + "/invoices/generate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingPeriod\":\"Nov 2026\",\"pricePerStudentInr\":300}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eligibleStudents").value(2))
                .andExpect(jsonPath("$.amountInr").value(600.0))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        String invoiceNumber = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(invoiceResult.getResponse().getContentAsString()).path("invoiceNumber").asText();
        var invoice = invoiceRepository.findByInvoiceNumber(invoiceNumber).orElseThrow();
        invoice.setGatewayOrderId("order_InvoiceIntegrationTest");
        invoiceRepository.save(invoice);
        String invoiceEvent = event.replace("pay_IntegrationTest", "pay_InvoiceIntegrationTest")
                .replace("order_IntegrationTest", "order_InvoiceIntegrationTest");
        String wrongAmount = invoiceEvent.formatted(59999L);
        mockMvc.perform(post("/api/v1/billing/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON).content(wrongAmount)
                        .header("X-Razorpay-Signature", sign(wrongAmount, webhookSecret)))
                .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertEquals("PENDING",
                invoiceRepository.findByInvoiceNumber(invoiceNumber).orElseThrow().getStatus());

        String invoiceCaptured = invoiceEvent.formatted(60000L);
        mockMvc.perform(post("/api/v1/billing/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON).content(invoiceCaptured)
                        .header("X-Razorpay-Signature", sign(invoiceCaptured, webhookSecret)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/billing/institutes/" + instAId + "/invoices")
                        .header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PAID"));
        mockMvc.perform(get("/api/v1/billing/institutes/" + instAId + "/invoices")
                        .header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isForbidden());
        gatewayConfigRepository.delete(gateway);
    }

    private String sign(String body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return res.getResponse().getContentAsString().split("\"token\":\"")[1].split("\"")[0];
    }

    private String registerInstitute(String name, String adminEmail) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register/institute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instituteName\":\"" + name + "\",\"city\":\"Pune\",\"primaryBranchName\":\"Main\",\"pricingModel\":\"PER_STUDENT\",\"adminFullName\":\"Admin\",\"adminEmail\":\"" + adminEmail + "\",\"password\":\"Pass@123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return res.getResponse().getContentAsString().split("\"instituteId\":")[1].split(",")[0];
    }

    private String registerExternalStudent(String name, String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register/external")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"" + name + "\",\"email\":\"" + email + "\",\"password\":\"Pass@123\",\"boardName\":\"CBSE\",\"classLevel\":\"Class 12\",\"targetExamCode\":\"NEET\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return res.getResponse().getContentAsString().split("\"token\":\"")[1].split("\"")[0];
    }
}
