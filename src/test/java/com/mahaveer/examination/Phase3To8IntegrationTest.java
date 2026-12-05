package com.mahaveer.examination;

import com.mahaveer.examination.ai.AiTextGenerator.TokenUsage;
import com.mahaveer.examination.ai.GoogleCloudInstituteAiProvider;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqBatch;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqDraft;
import com.mahaveer.examination.dto.AiUsageDtos.Feature;
import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.entity.ExternalOrderEntity;
import com.mahaveer.examination.entity.PaymentGatewayConfigEntity;
import com.mahaveer.examination.repository.ExternalOrderRepository;
import com.mahaveer.examination.repository.InstituteInvoiceRepository;
import com.mahaveer.examination.repository.PaymentGatewayConfigRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.AiUsageService;
import com.mahaveer.examination.service.ExamEngineService;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.ai.institute-pilot-enabled=true")
@AutoConfigureMockMvc
class Phase3To8IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ExamEngineService examEngine;

    @Autowired
    private ExternalOrderRepository orderRepository;

    @Autowired
    private PaymentGatewayConfigRepository gatewayConfigRepository;

    @Autowired
    private InstituteInvoiceRepository invoiceRepository;

    @Autowired
    private AiUsageService aiUsage;

    @MockitoBean
    private GoogleCloudInstituteAiProvider instituteProvider;

    @Test
    void institutePilotUsesApprovedProjectAndSnapshotsAgreedSoftwarePrice() throws Exception {
        when(instituteProvider.id()).thenReturn(GoogleCloudInstituteAiProvider.ID);
        when(instituteProvider.generate(any(), any(), any(), any())).thenAnswer(invocation -> {
            Consumer<TokenUsage> usage = invocation.getArgument(3);
            usage.accept(new TokenUsage("gemini-test", 35, 55, 100));
            return new GeneratedMcqBatch(List.of(new GeneratedMcqDraft(
                    "Which choice is correct?", "One", "Two", "Three", "Four", "A", "One is correct.")));
        }).thenThrow(new IllegalStateException("Institute provider unavailable"));

        String admin = "Bearer " + login("admin@mahaveeredutech.in", "Admin@2026");
        String email = "direct-ai-pilot@mahaveer.test";
        String institute = registerInstitute("Direct AI Pilot", email);
        mockMvc.perform(post("/api/v1/admin/institutes/" + institute + "/approve").header("Authorization", admin))
                .andExpect(status().isOk());
        String owner = "Bearer " + login(email, "Pass@123");
        String base = "/api/v1/institutes/" + institute + "/ai-pilot";
        String connect = """
                {"provider":"GOOGLE_VERTEX","projectId":"aa-pilot-123","location":"global","model":"gemini-test",
                 "serviceAccount":"mah-ai@aa-pilot-123.iam.gserviceaccount.com","enabled":true}
                """;
        mockMvc.perform(put(base + "/connection").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(connect))
                .andExpect(status().isConflict());
        mockMvc.perform(put(base + "/software-price").header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyFeePaise\":120001}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(base + "/software-price").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyFeePaise\":120001.9}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(base + "/software-price").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyFeePaise\":120001}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(put(base + "/connection").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(connect))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(base).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.connection.projectId").doesNotExist())
                .andExpect(jsonPath("$.monthlyFeePaise").value(120001));

        String invoice = base + "/invoices/2026-12";
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> issue = () -> mockMvc.perform(put(invoice).header("Authorization", admin))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.amountInr").value(1200.01))
                    .andExpect(jsonPath("$.invoiceType").value("AI_SOFTWARE"))
                    .andExpect(jsonPath("$.invoiceNumber").value("INV-AI-" + institute + "-2026-12"))
                    .andReturn().getResponse().getStatus();
            var issued = pool.invokeAll(List.of(issue, issue));
            Assertions.assertEquals(200, issued.get(0).get());
            Assertions.assertEquals(200, issued.get(1).get());
        } finally {
            pool.shutdownNow();
        }
        Assertions.assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM institute_invoices WHERE institute_id = ? AND invoice_type = 'AI_SOFTWARE'
                """, Integer.class, Long.parseLong(institute)));
        mockMvc.perform(put(base + "/software-price").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyFeePaise\":130002}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(put(invoice).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amountInr").value(1200.01));
        mockMvc.perform(put(base + "/invoices/2027-01").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amountInr").value(1300.02));

        var localSubject = mockMvc.perform(post("/api/v1/subjects/institute/" + institute)
                        .header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"AI Pilot subject\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("AI Pilot subject")).andReturn();
        long subject = JsonMapper.builder().build().readTree(localSubject.getResponse().getContentAsString()).path("id").asLong();
        String prompt = """
                {"subjectId":%d,"chapter":"One","topic":"Two","difficulty":"Easy","count":1}
                """.formatted(subject);
        String generation = "/api/v1/ai/questions/generate";
        mockMvc.perform(post(generation).header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON).content(prompt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(generation).param("instituteId", institute).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(prompt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(generation).param("instituteId", institute).header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON).content(prompt))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.createdCount").value(1));
        mockMvc.perform(post(generation).param("instituteId", institute).header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON).content(prompt))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Institute provider unavailable"));
        Assertions.assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM ai_usage_events WHERE institute_id = ? AND total_tokens = 100
                    AND billing_source = 'INSTITUTE_PROJECT' AND provider = 'GOOGLE_VERTEX'
                    AND provider_project_id = 'aa-pilot-123'
                """, Integer.class, Long.parseLong(institute)));
    }

    @Test
    void aiUsageReportsFilteredTokensAndAllowancesOnlyToPlatformAdmins() throws Exception {
        String url = "/api/v1/admin/ai-usage";
        String admin = "Bearer " + login("admin@mahaveeredutech.in", "Admin@2026");
        String studentEmail = "ai-usage-student@mahaveer.test";
        String student = "Bearer " + registerExternalStudent("AI Usage Student", studentEmail);
        String instituteEmail = "ai-usage-institute@mahaveer.test";
        String instituteId = registerInstitute("AI Usage Institute", instituteEmail);
        mockMvc.perform(post("/api/v1/admin/institutes/" + instituteId + "/approve").header("Authorization", admin))
                .andExpect(status().isOk());

        Long ownerId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, instituteEmail);
        Long studentId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, studentEmail);
        aiUsage.record(new AuthPrincipal(ownerId, instituteEmail, RoleType.INSTITUTE_ADMIN),
                Feature.QUESTION_GENERATION, new TokenUsage("gemini-test", 40, 50, 100));
        aiUsage.record(new AuthPrincipal(studentId, studentEmail, RoleType.EXTERNAL_STUDENT),
                Feature.QUESTION_EXPLANATION, new TokenUsage("gemini-test", null, null, null));

        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        mockMvc.perform(get(url).param("from", today).param("to", today).header("Authorization", student))
                .andExpect(status().isForbidden());
        String allowanceUrl = url + "/allowances/" + instituteId;
        mockMvc.perform(put(allowanceUrl).header("Authorization", student)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyTokens\":150}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(url).param("from", today).param("to", today).param("user", "ai-usage-").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.requests").value(2))
                .andExpect(jsonPath("$.totals.meteredRequests").value(1))
                .andExpect(jsonPath("$.totals.totalTokens").value(100))
                .andExpect(jsonPath("$.institutes[0].name").value("AI Usage Institute"))
                .andExpect(jsonPath("$.institutes[1].name").value("Independent students"))
                .andExpect(jsonPath("$.users[0].email").value(instituteEmail));
        mockMvc.perform(get(url).param("from", today).param("to", today)
                        .param("instituteId", instituteId).param("user", "AI-USAGE-INSTITUTE")
                        .param("feature", "QUESTION_GENERATION").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.requests").value(1))
                .andExpect(jsonPath("$.features[0].usage.outputTokens").value(50));
        mockMvc.perform(get(url).param("from", "2000-01-01").param("to", "2000-01-02").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.requests").value(0));

        mockMvc.perform(put(allowanceUrl).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyTokens\":150}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(put(allowanceUrl).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyTokens\":200}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(url + "/allowances").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthStart").exists());
        Assertions.assertEquals(100L, aiUsage.allowances().institutes().stream()
                .filter(row -> row.instituteId() == Long.parseLong(instituteId)).findFirst().orElseThrow().remainingTokens());

        mockMvc.perform(put(allowanceUrl).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyTokens\":null}"))
                .andExpect(status().isNoContent());
        Assertions.assertNull(aiUsage.allowances().institutes().stream()
                .filter(row -> row.instituteId() == Long.parseLong(instituteId)).findFirst().orElseThrow().monthlyTokens());
    }

    @Test
    void aiStreamRequiresAuthenticationAndCompletesAsyncDispatch() throws Exception {
        String endpoint = "/api/v1/ai/questions/generate-stream";
        String payload = """
                {"subjectId":9223372036854775807,"chapter":"Thermodynamics",
                 "topic":"Entropy","difficulty":"Hard","count":1}
                """;

        mockMvc.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());

        String adminToken = login("admin@mahaveeredutech.in", "Admin@2026");
        MvcResult stream = mockMvc.perform(post(endpoint)
                        .header("Authorization", "Bearer " + adminToken)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(stream))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"stage\":\"ERROR\"")));
    }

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
        var platformSubject = mockMvc.perform(post("/api/v1/subjects").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Physics\"}"))
                .andExpect(status().isCreated()).andReturn();
        var subjectJson = JsonMapper.builder().build();
        long platformSubjectId = subjectJson.readTree(platformSubject.getResponse().getContentAsString()).path("id").asLong();
        String subjectsA = "/api/v1/subjects/institute/" + instAId;
        String subjectsB = "/api/v1/subjects/institute/" + instBId;
        var localSubject = mockMvc.perform(post(subjectsA).header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Physics\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Physics")).andReturn();
        long localSubjectId = subjectJson.readTree(localSubject.getResponse().getContentAsString()).path("id").asLong();
        mockMvc.perform(post(subjectsB).header("Authorization", "Bearer " + instBToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Physics\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post(subjectsA).header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"physics\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get(subjectsA).header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(subjectsA).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/subjects").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + localSubjectId + ")]").isEmpty());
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
        mockMvc.perform(post("/api/v1/questions").param("instituteId", instAId)
                        .header("Authorization", "Bearer " + instAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload.replace("\"subjectName\": \"Physics\"", "\"subjectId\": " + platformSubjectId)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/questions").param("instituteId", instBId)
                        .header("Authorization", "Bearer " + instBToken).contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload.replace("\"subjectName\": \"Physics\"", "\"subjectId\": " + localSubjectId)))
                .andExpect(status().isBadRequest());
        MvcResult qRes = mockMvc.perform(post("/api/v1/questions").param("instituteId", instAId)
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.qaStatus").value("DRAFT"))
                .andExpect(jsonPath("$.subjectId").value(localSubjectId))
                .andReturn();
        String privateId = qRes.getResponse().getContentAsString().split("\"id\":")[1].split(",")[0];

        String questionById = "$[?(@.id == " + privateId + ")]";
        String submitRoute = "/api/v1/questions/" + privateId + "/submit-for-review";
        String instituteBank = "/api/v1/questions/institute/" + instAId;
        String instituteStatus = instituteBank + "/" + privateId + "/status";
        mockMvc.perform(get(instituteBank + "/review").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/questions").param("instituteId", instAId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload.replace("PHY-E2E-001", "PHY-PLATFORM-PRIVATE-001")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/questions/mine").param("instituteId", instAId).header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + privateId + " && @.qaStatus == 'DRAFT')]").isNotEmpty());
        mockMvc.perform(get("/api/v1/questions/mine").param("instituteId", instBId).header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath(questionById).isEmpty());
        mockMvc.perform(post(submitRoute).header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/questions").param("qaStatus", "DRAFT")
                        .header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath(questionById).isEmpty());
        mockMvc.perform(get("/api/v1/questions").param("qaStatus", "DRAFT")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath(questionById).isEmpty());
        mockMvc.perform(patch("/api/v1/questions/" + privateId + "/status")
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qaStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(submitRoute).header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(post(submitRoute).header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(instituteBank + "/review")
                        .header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath(questionById).isNotEmpty());
        mockMvc.perform(patch(instituteStatus)
                        .header("Authorization", "Bearer " + instBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qaStatus\":\"APPROVED\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(instituteStatus)
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qaStatus\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qaStatus").value("APPROVED"));
        mockMvc.perform(patch(instituteStatus)
                        .header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qaStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qaStatus").value("PUBLISHED"));
        mockMvc.perform(get("/api/v1/questions/mine").param("instituteId", instAId).header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + privateId + " && @.qaStatus == 'PUBLISHED')]").isNotEmpty());
        mockMvc.perform(get("/api/v1/questions/institute/" + instBId)
                        .header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk()).andExpect(jsonPath(questionById).isEmpty());
        mockMvc.perform(post("/api/v1/tests").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"Private question must stay private","examCode":"NEET","category":"Mock",
                                "durationMinutes":30,"accessScope":"FREE_DEMO","questionIds":[%s]}
                                """.formatted(privateId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/tests").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"Platform cannot reuse a private question","examCode":"NEET","category":"Mock",
                                "durationMinutes":30,"accessScope":"INSTITUTE_ASSIGNED","ownerInstituteId":%s,"questionIds":[%s]}
                                """.formatted(instAId, privateId)))
                .andExpect(status().isForbidden());
        var sharedQuestion = mockMvc.perform(post("/api/v1/questions").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload.replace("PHY-E2E-001", "PHY-SHARED-001")))
                .andExpect(status().isCreated()).andReturn();
        String qId = JsonMapper.builder().build().readTree(sharedQuestion.getResponse().getContentAsString()).path("id").asText();
        mockMvc.perform(patch("/api/v1/questions/" + qId + "/status").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"qaStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isOk());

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
                        .content("""
                                {"title":"Sankalp Batch Test","examCode":"NEET","category":"Batch Test","durationMinutes":20,
                                "accessScope":"INSTITUTE_ASSIGNED","ownerInstituteId":%s,"questionIds":[%s,%s]}
                                """.formatted(instAId, privateId, qId)))
                .andExpect(status().isCreated())
                .andReturn();
        String instTestId = instTestRes.getResponse().getContentAsString().split("\"id\":")[1].split(",")[0];
        mockMvc.perform(get("/api/v1/tests").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + instTestId + ")]").isEmpty());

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
        long practiceId = JsonMapper.builder().build()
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
        long teacherId = JsonMapper.builder().build()
                .readTree(facultyResult.getResponse().getContentAsString()).path("userId").asLong();
        String teacherToken = login("assigned.teacher@sankalp.in", "Teacher@2026");
        String teacherSession = "Bearer " + teacherToken;
        var reviewDraft = mockMvc.perform(post("/api/v1/questions").param("instituteId", instAId)
                        .header("Authorization", teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(qPayload.replace("PHY-E2E-001", "PHY-FACULTY-REVIEW-001")))
                .andExpect(status().isCreated()).andReturn();
        String reviewId = subjectJson.readTree(reviewDraft.getResponse().getContentAsString()).path("id").asText();
        mockMvc.perform(get("/api/v1/questions/mine").param("instituteId", instAId).header("Authorization", teacherSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + reviewId + " && @.qaStatus == 'DRAFT')]").isNotEmpty());
        mockMvc.perform(get(instituteBank + "/review").header("Authorization", teacherSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + reviewId + ")]").isEmpty());
        mockMvc.perform(post("/api/v1/questions/" + reviewId + "/submit-for-review")
                        .header("Authorization", teacherSession))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(instituteBank + "/review").header("Authorization", teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + reviewId + " && @.qaStatus == 'REVIEW')]").isNotEmpty());
        mockMvc.perform(get(instituteBank + "/review").header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + reviewId + " && @.qaStatus == 'REVIEW')]").isNotEmpty());
        mockMvc.perform(get(instituteBank + "/review").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        String otherBank = "/api/v1/questions/institute/" + instBId;
        mockMvc.perform(get(otherBank + "/review").header("Authorization", teacherSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(otherBank + "/" + reviewId + "/status").header("Authorization", teacherSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"qaStatus\":\"APPROVED\"}"))
                .andExpect(status().isForbidden());
        String facultyReviewStatus = instituteBank + "/" + reviewId + "/status";
        mockMvc.perform(patch(facultyReviewStatus).header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"qaStatus\":\"APPROVED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.qaStatus").value("APPROVED"));
        mockMvc.perform(patch(facultyReviewStatus).header("Authorization", teacherSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"qaStatus\":\"PUBLISHED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.qaStatus").value("PUBLISHED"));
        mockMvc.perform(get(instituteBank + "/review").header("Authorization", teacherSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + reviewId + ")]").isEmpty());
        mockMvc.perform(get("/api/v1/questions").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + reviewId + ")]").isEmpty());
        mockMvc.perform(get(otherBank).header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + reviewId + ")]").isEmpty());
        mockMvc.perform(get(subjectsA).header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Physics"));
        mockMvc.perform(post(subjectsA).header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Faculty subject\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(subjectsA + "/" + localSubjectId).header("Authorization", "Bearer " + instAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Physics\",\"active\":false}"))
                .andExpect(status().isOk());
        mockMvc.perform(get(subjectsA).header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get(subjectsA).param("manage", "true").header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].active").value(false));
        mockMvc.perform(get(instituteBank)
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath(questionById).isNotEmpty());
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

        mockMvc.perform(put("/api/v1/questions/bookmarks/" + practiceId)
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/questions/bookmarks").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(delete("/api/v1/questions/bookmarks/" + practiceId)
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isNoContent());

        // 9. ACCESS-02 & ACCESS-03: Unpaid external student blocked from both
        mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/exams/tests/" + instTestId + "/start").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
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
        long productId = JsonMapper.builder().build()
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
        mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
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
                """, Long.parseLong(paidTestId), Timestamp.from(Instant.now().minusSeconds(60)), ordNum1);
        mockMvc.perform(get("/api/v1/billing/external/entitlements/me")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // 11. Start & Submit paid exam -> server-side scoring (+4)
        MvcResult startRes = mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andReturn();
        String attemptId = startRes.getResponse().getContentAsString().split("\"attemptId\":")[1].split(",")[0];

        mockMvc.perform(put("/api/v1/exams/attempts/" + attemptId + "/draft")
                        .header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"answers":[{"questionId":%s,"selectedOption":"B","paletteState":"ANSWERED","timeSpentSec":12}]}
                                """.formatted(qId)))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start")
                        .header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").value(Long.parseLong(attemptId)))
                .andExpect(jsonPath("$.savedAnswers[0].selectedOption").value("B"));
        String startRoute = "/api/v1/exams/tests/" + paidTestId + "/start";
        mockMvc.perform(post(startRoute).header("X-Exam-Editor", "22222222-2222-4222-8222-222222222222")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ANOTHER_SESSION"));
        mockMvc.perform(post(startRoute).param("takeover", "true").header("X-Exam-Editor", "22222222-2222-4222-8222-222222222222")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.attemptId").value(Long.parseLong(attemptId)));
        mockMvc.perform(put("/api/v1/exams/attempts/" + attemptId + "/draft").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"answers\":[]}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post(startRoute).param("takeover", "true").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.savedAnswers[0].selectedOption").value("B"));

        mockMvc.perform(post("/api/v1/exams/attempts/" + attemptId + "/submit").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"questionId\":" + qId + ",\"selectedOption\":\"B\",\"paletteState\":\"ANSWERED\",\"timeSpentSec\":45}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(4.0))
                .andExpect(jsonPath("$.correctCount").value(1));

        mockMvc.perform(get("/api/v1/exams/attempts/me").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].records[0].review.correctOption").value("B"));

        var expiring = mockMvc.perform(post("/api/v1/exams/tests/" + paidTestId + "/start").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.questions[0].correctOption").doesNotExist())
                .andReturn();
        long expiredId = JsonMapper.builder().build()
                .readTree(expiring.getResponse().getContentAsString()).path("attemptId").asLong();
        String expiredStatusRoute = "/api/v1/exams/attempts/" + expiredId + "/status";
        mockMvc.perform(get(expiredStatusRoute).header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.resultsAvailable").value(false));
        mockMvc.perform(put("/api/v1/exams/attempts/" + expiredId + "/draft").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"answers":[{"questionId":%s,"selectedOption":"B"}]}
                                """.formatted(qId)))
                .andExpect(status().isNoContent());
        jdbc.update("update test_attempts set expires_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(60)), expiredId);
        mockMvc.perform(post("/api/v1/exams/attempts/" + expiredId + "/submit").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                        .header("Authorization", "Bearer " + extToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"questionId\":" + qId + ",\"selectedOption\":\"B\"}]}"))
                .andExpect(status().isConflict());

        examEngine.finalizeExpiredAttempt(expiredId);
        examEngine.finalizeExpiredAttempt(expiredId);
        Assertions.assertEquals(1, jdbc.queryForObject(
                "select correct_count from test_attempts where id = ? and status = 'SUBMITTED'", Integer.class, expiredId));
        mockMvc.perform(get(expiredStatusRoute).header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submittedAt").exists()).andExpect(jsonPath("$.resultsAvailable").value(true));

        var workers = Executors.newFixedThreadPool(2);
        try {
            var concurrentStart = (Callable<Integer>) () -> mockMvc
                    .perform(post("/api/v1/exams/tests/" + paidTestId + "/start").header("X-Exam-Editor", "11111111-1111-4111-8111-111111111111")
                            .header("Authorization", "Bearer " + extToken))
                    .andReturn().getResponse().getStatus();
            var results = workers.invokeAll(List.of(concurrentStart, concurrentStart));
            Assertions.assertEquals(Set.of(200),
                    Set.copyOf(List.of(results.get(0).get(), results.get(1).get())));
        } finally {
            workers.shutdownNow();
        }

        var shuffleTest = mockMvc.perform(post("/api/v1/tests")
                        .header("Authorization", "Bearer " + adminToken).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Shuffled Review Test","examCode":"NEET","category":"Mock","durationMinutes":30,
                                "accessScope":"FREE_DEMO","questionIds":[%s],"shuffleQuestions":true,"shuffleChoices":true,"recordActivity":true}
                                """.formatted(qId)))
                .andExpect(status().isCreated()).andReturn();
        var json = JsonMapper.builder().build();
        long shuffleId = json.readTree(shuffleTest.getResponse().getContentAsString()).path("id").asLong();
        String shuffleRoute = "/api/v1/exams/tests/" + shuffleId + "/start";
        String editor = "11111111-1111-4111-8111-111111111111";
        var shuffled = mockMvc.perform(post(shuffleRoute).header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andReturn();
        var payload = json.readTree(shuffled.getResponse().getContentAsString());
        long shuffleAttempt = payload.path("attemptId").asLong();
        var options = payload.path("questions").get(0).path("options");
        String chosen = options.properties().stream()
                .filter(entry -> "5 m/s^2".equals(entry.getValue().asText()))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
        var resumed = mockMvc.perform(post(shuffleRoute).header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andReturn();
        Assertions.assertEquals(options,
                json.readTree(resumed.getResponse().getContentAsString()).path("questions").get(0).path("options"));
        mockMvc.perform(post("/api/v1/exams/attempts/" + shuffleAttempt + "/activity").header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TAB_HIDDEN\"}")).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/exams/attempts/" + shuffleAttempt + "/submit").header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"answers":[{"questionId":%s,"selectedOption":"%s"}]}
                                """.formatted(qId, chosen)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correctCount").value(1));
        mockMvc.perform(get("/api/v1/exams/attempt-review").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/exams/attempt-review").header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.attempts.length()").value(0));
        mockMvc.perform(get("/api/v1/exams/attempt-review").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts[?(@.id == " + shuffleAttempt + ")].activity[0].type").isNotEmpty());

        var strictTest = mockMvc.perform(post("/api/v1/tests")
                        .header("Authorization", "Bearer " + adminToken).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Strict Review Test","examCode":"NEET","category":"Mock","durationMinutes":30,
                                "accessScope":"FREE_DEMO","questionIds":[%s],"strictMode":true,"attemptLimit":2,
                                "opensAt":"%s","closesAt":"%s","releaseScoresAt":"%s"}
                                """.formatted(qId, Instant.now().minusSeconds(60), Instant.now().plusSeconds(1800),
                                        Instant.now().plusSeconds(3600))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shuffleQuestions").value(true))
                .andExpect(jsonPath("$.shuffleChoices").value(true))
                .andReturn();
        long strictTestId = json.readTree(strictTest.getResponse().getContentAsString()).path("id").asLong();
        String strictStart = "/api/v1/exams/tests/" + strictTestId + "/start";
        mockMvc.perform(post(strictStart).header("X-Exam-Editor", editor).header("Authorization", "Bearer " + extToken))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FULLSCREEN_REQUIRED"));
        var strictAttempt = mockMvc.perform(post(strictStart).param("fullscreen", "true")
                        .header("X-Exam-Editor", editor).header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.strictMode").value(true))
                .andExpect(jsonPath("$.strictViolations").value(0)).andReturn();
        var strictPayload = json.readTree(strictAttempt.getResponse().getContentAsString());
        long strictId = strictPayload.path("attemptId").asLong();
        String strictRoute = "/api/v1/exams/attempts/" + strictId;
        String strictChoice = strictPayload.path("questions").get(0).path("options").properties().stream()
                .filter(entry -> "5 m/s^2".equals(entry.getValue().asText()))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
        String strictDraft = """
                {"answers":[{"questionId":%s,"selectedOption":"%s"}]}
                """.formatted(qId, strictChoice);
        mockMvc.perform(put(strictRoute + "/draft").header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON).content(strictDraft))
                .andExpect(status().isNoContent());
        for (int violation = 1; violation <= 5; violation++) {
            String violationEvent = """
                    {"type":"%s","eventId":"%s"}
                    """.formatted(violation % 2 == 0 ? "FULLSCREEN_EXIT" : "TAB_HIDDEN", UUID.randomUUID());
            for (int retry = 0; retry < 2; retry++) {
                mockMvc.perform(post(strictRoute + "/activity").header("X-Exam-Editor", editor)
                                .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON).content(violationEvent))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.strictViolations").value(violation))
                        .andExpect(jsonPath("$.endedByViolationLimit").value(violation == 5));
            }
            if (violation == 1) {
                mockMvc.perform(post(strictRoute + "/activity").header("X-Exam-Editor", editor)
                                .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"type":"RECONNECTED"}
                                        """))
                        .andExpect(status().isNoContent());
                mockMvc.perform(post(strictStart).param("fullscreen", "true")
                                .header("X-Exam-Editor", editor).header("Authorization", "Bearer " + extToken))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.attemptId").value(strictId))
                        .andExpect(jsonPath("$.strictViolations").value(1));
            }
        }
        mockMvc.perform(put(strictRoute + "/draft").header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + extToken).contentType(MediaType.APPLICATION_JSON).content(strictDraft))
                .andExpect(status().isConflict());
        mockMvc.perform(post(strictStart).param("fullscreen", "true")
                        .header("X-Exam-Editor", editor).header("Authorization", "Bearer " + extToken))
                .andExpect(status().isForbidden());
        var review = mockMvc.perform(get("/api/v1/exams/attempt-review").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        var reviewRows = json.readTree(review.getResponse().getContentAsString()).path("attempts");
        var strictReview = reviewRows.valueStream().filter(row -> row.path("id").asLong() == strictId).findFirst().orElseThrow();
        Assertions.assertTrue(strictReview.path("endedByViolationLimit").asBoolean());
        Assertions.assertEquals(5, strictReview.path("strictViolations").asInt());
        Assertions.assertEquals(6, strictReview.path("activity").size());
        Assertions.assertEquals("SUBMITTED", strictReview.path("status").asText());
        Assertions.assertEquals(4, strictReview.path("score").asInt());
        mockMvc.perform(get(strictRoute + "/status").header("Authorization", "Bearer " + extToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.endedByViolationLimit").value(true))
                .andExpect(jsonPath("$.releaseScoresAt").exists()).andExpect(jsonPath("$.resultsAvailable").value(false))
                .andExpect(jsonPath("$.score").doesNotExist());

        String singleEmail = "single-exam-student@example.test";
        String singleToken = registerExternalStudent("Single exam student", singleEmail);
        mockMvc.perform(get(expiredStatusRoute).header("Authorization", "Bearer " + singleToken))
                .andExpect(status().isForbidden());
        Long singleUserId = jdbc.queryForObject("select id from users where email = ?", Long.class, singleEmail);
        long singleTestId = Long.parseLong(paidTestId);
        var singleOrder = orderRepository.save(ExternalOrderEntity.builder()
                .orderNumber("ORD-EXT-INDIVIDUAL-TEST").userId(singleUserId).testId(singleTestId)
                .amountInr(order.getAmountInr()).gatewayOrderId("order_SingleExam")
                .checkoutKeyId(gateway.getKeyId()).build());
        jdbc.update("update external_orders set amount_inr = (select price_inr from tests where id = ?) where id = ?",
                singleTestId, singleOrder.getId());
        String singleCheckout = "/api/v1/billing/external/tests/" + singleTestId + "/checkout";
        mockMvc.perform(post(singleCheckout).header("Authorization", "Bearer " + singleToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountPaise").value(14900))
                .andExpect(jsonPath("$.gatewayOrderId").value("order_SingleExam"));
        String singleCapture = event.replace("IntegrationTest", "SingleExam").formatted(14900);
        mockMvc.perform(post("/api/v1/billing/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON)
                        .content(singleCapture).header("X-Razorpay-Signature", sign(singleCapture, webhookSecret)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/billing/external/entitlements/me").header("Authorization", "Bearer " + singleToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].testId").value(singleTestId))
                .andExpect(jsonPath("$[0].examCode").doesNotExist());
        mockMvc.perform(post(singleCheckout).header("Authorization", "Bearer " + singleToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post(startRoute).header("X-Exam-Editor", editor).header("Authorization", "Bearer " + singleToken))
                .andExpect(status().isOk());
        var singleCatalog = mockMvc.perform(get("/api/v1/tests").header("Authorization", "Bearer " + singleToken))
                .andExpect(status().isOk()).andReturn();
        var purchasedExam = json.readTree(singleCatalog.getResponse().getContentAsString()).valueStream()
                .filter(test -> test.path("id").asLong() == singleTestId).findFirst().orElseThrow();
        Assertions.assertTrue(purchasedExam.path("canResume").asBoolean());
        Assertions.assertEquals(1, purchasedExam.path("attemptsUsed").asInt());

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

        String invoiceNumber = JsonMapper.builder().build()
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
        Assertions.assertEquals("PENDING",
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
        String batchStudentToken = login("amit.j@student.in", "Pass@123");
        var batchStart = mockMvc.perform(post("/api/v1/exams/tests/" + instTestId + "/start")
                        .header("X-Exam-Editor", editor).header("Authorization", "Bearer " + batchStudentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].subject").value("Physics"))
                .andExpect(jsonPath("$.questions[0].subjectId").value(localSubjectId))
                .andExpect(jsonPath("$.questions[0].instituteSubject").value(true))
                .andExpect(jsonPath("$.questions[1].subject").value("Physics"))
                .andExpect(jsonPath("$.questions[1].subjectId").value(platformSubjectId))
                .andExpect(jsonPath("$.questions[1].instituteSubject").value(false))
                .andReturn();
        long batchAttemptId = json.readTree(batchStart.getResponse().getContentAsString()).path("attemptId").asLong();
        mockMvc.perform(post("/api/v1/exams/attempts/" + batchAttemptId + "/submit").header("X-Exam-Editor", editor)
                        .header("Authorization", "Bearer " + batchStudentToken).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"answers":[{"questionId":%s,"selectedOption":"B"},{"questionId":%s,"selectedOption":"B"}]}
                                """.formatted(privateId, qId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correctCount").value(2));
        mockMvc.perform(get("/api/v1/exams/attempt-review").param("instituteId", instAId)
                        .header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts[0].id").value(batchAttemptId))
                .andExpect(jsonPath("$.attempts[0].batchId").value(Long.parseLong(batchId)))
                .andExpect(jsonPath("$.attempts[0].correctCount").value(2))
                .andExpect(jsonPath("$.topics.length()").value(2))
                .andExpect(jsonPath("$.topics[?(@.subjectId == " + localSubjectId + " && @.answered == 1)]").isNotEmpty())
                .andExpect(jsonPath("$.topics[?(@.subjectId == " + platformSubjectId + " && @.answered == 1)]").isNotEmpty());
        mockMvc.perform(get("/api/v1/exams/attempt-review").param("instituteId", instAId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topics[?(@.subjectId == " + localSubjectId + ")]").isEmpty());
        mockMvc.perform(get("/api/v1/exams/attempt-review").param("instituteId", instAId)
                        .header("Authorization", "Bearer " + instBToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.topics.length()").value(0));

        String revenueUrl = "/api/v1/billing/admin/monthly-revenue";
        mockMvc.perform(get(revenueUrl).header("Authorization", "Bearer " + instAToken))
                .andExpect(status().isForbidden());
        var revenue = mockMvc.perform(get(revenueUrl).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(6)).andReturn();
        var months = json.readTree(revenue.getResponse().getContentAsString());
        Assertions.assertEquals(600.0, months.valueStream().mapToDouble(month -> month.path("instituteInr").asDouble()).sum());
        Assertions.assertEquals(order.getAmountInr().doubleValue() + 149.0,
                months.valueStream().mapToDouble(month -> month.path("externalInr").asDouble()).sum());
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
