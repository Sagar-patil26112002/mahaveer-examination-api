package com.mahaveer.examination;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthAndExamFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void reg04ExternalStudentSignupAndRbacIsolation() throws Exception {
        String payload = """
                {
                  "fullName": "Rohan Kulkarni",
                  "email": "rohan.k@student.in",
                  "phone": "+919822011999",
                  "password": "Password@123",
                  "boardName": "CBSE",
                  "classLevel": "Class 12",
                  "targetExamCode": "NEET"
                }
                """;

        MvcResult res = mockMvc.perform(post("/api/v1/auth/register/external")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("EXTERNAL_STUDENT"))
                .andExpect(jsonPath("$.accountContext").value("INDEPENDENT_EXTERNAL"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String body = res.getResponse().getContentAsString();
        String token = body.split("\"token\":\"")[1].split("\"")[0];

        // External student must NOT be allowed to access Platform Admin institute approval endpoints
        mockMvc.perform(get("/api/v1/admin/institutes/pending")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void reg01InstituteRegistrationAndSuperAdminApprovalPlusCustomExamTrack() throws Exception {
        String instPayload = """
                {
                  "instituteName": "Apex Science Academy",
                  "city": "Pune, MH",
                  "primaryBranchName": "FC Road",
                  "pricingModel": "PER_STUDENT",
                  "adminFullName": "Prof. Deshmukh",
                  "adminEmail": "director@apexscience.in",
                  "password": "Password@123"
                }
                """;

        MvcResult instRes = mockMvc.perform(post("/api/v1/auth/register/institute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(instPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andReturn();

        String instBody = instRes.getResponse().getContentAsString();
        String instId = instBody.split("\"instituteId\":")[1].split(",")[0];

        // Login as seeded Platform Super Admin
        MvcResult adminLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@mahaveeredutech.in\",\"password\":\"Admin@2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("PLATFORM_ADMIN"))
                .andReturn();

        String adminToken = adminLogin.getResponse().getContentAsString().split("\"token\":\"")[1].split("\"")[0];

        // Approve institute
        mockMvc.perform(post("/api/v1/admin/institutes/" + instId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        var subjectResponse = mockMvc.perform(post("/api/v1/subjects")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Algorithms\"}"))
                .andExpect(status().isCreated()).andReturn();
        long subjectId = JsonMapper.builder().build()
                .readTree(subjectResponse.getResponse().getContentAsString()).path("id").asLong();
        mockMvc.perform(post("/api/v1/subjects")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"algorithms\"}"))
                .andExpect(status().isConflict());

        // Create custom exam track (any exam creation flow)
        String examPayload = """
                {
                  "code": "GATE_CS",
                  "name": "GATE Computer Science",
                  "category": "Engineering",
                  "description": "Graduate Aptitude Test in Engineering",
                  "defaultCorrectMarks": 2,
                  "defaultIncorrectMarks": -0.66,
                  "defaultDurationMinutes": 180,
                  "subjectIds": [%d]
                }
                """.formatted(subjectId);

        mockMvc.perform(post("/api/v1/exams")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(examPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("GATE_CS"))
                .andExpect(jsonPath("$.linkedSubjects[0].id").value(subjectId));
        mockMvc.perform(patch("/api/v1/subjects/" + subjectId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Data Structures\",\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/v1/exams"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='GATE_CS')].linkedSubjects[0].name").value("Data Structures"));
    }
}
