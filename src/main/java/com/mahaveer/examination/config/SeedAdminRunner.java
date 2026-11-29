package com.mahaveer.examination.config;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
@RequiredArgsConstructor
public class SeedAdminRunner implements CommandLineRunner {

    private final UserRepository userRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final ExternalCustomerProfileRepository externalProfileRepository;
    private final InstituteRepository instituteRepository;
    private final BatchRepository batchRepository;
    private final InstituteEnrollmentRepository enrollmentRepository;
    private final InstituteFacultyRepository facultyRepository;
    private final BatchStudentRepository batchStudentRepository;
    private final TestRepository testRepository;
    private final TestQuestionRepository testQuestionRepository;
    private final QuestionRepository questionRepository;
    private final ExamAssignmentRepository assignmentRepository;
    private final ExternalProductPlanRepository productRepository;
    private final ExternalOrderRepository externalOrderRepository;
    private final ExamEntitlementRepository entitlementRepository;
    private final TestAttemptRepository attemptRepository;
    private final StudentAnswerRepository answerRepository;
    private final InstituteInvoiceRepository invoiceRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        // 1. Platform Super Admin
        seedUser("admin@mahaveeredutech.in", "Mahaveer Platform Super Admin", "Admin@2026", RoleType.PLATFORM_ADMIN);

        // 2. Demo External Student (B2C)
        UserEntity extStudent = seedUser("ananya.deshmukh@student.in", "Ananya Deshmukh", "Pass@123", RoleType.EXTERNAL_STUDENT);
        if (studentProfileRepository.count() == 0) {
            studentProfileRepository.save(StudentProfileEntity.builder()
                    .userId(extStudent.getId())
                    .boardName("CBSE")
                    .classLevel("Class 12")
                    .targetExamCode("NEET")
                    .build());
            externalProfileRepository.save(ExternalCustomerProfileEntity.builder()
                    .userId(extStudent.getId())
                    .status("ACTIVE")
                    .verifiedAt(Instant.now())
                    .build());
        }

        // 3. Demo Institute Admin (linked to seeded Sankalp Science Academy)
        UserEntity instAdmin = seedUser("rajesh@sankalp.in", "Dr. Rajesh Kulkarni", "Pass@123", RoleType.INSTITUTE_ADMIN);
        InstituteEntity sankalp = instituteRepository.findAll().stream()
                .filter(i -> "Sankalp Science Academy".equals(i.getName()))
                .findFirst()
                .orElse(null);
        if (sankalp != null && sankalp.getPrimaryAdminUserId() == null) {
            sankalp.setPrimaryAdminUserId(instAdmin.getId());
            sankalp = instituteRepository.save(sankalp);
        }

        // 4. Demo Institute Teacher & Student
        UserEntity instTeacher = seedUser("meera@sankalp.in", "Dr. Meera Joshi", "Pass@123", RoleType.INSTITUTE_TEACHER);
        UserEntity instStudent = seedUser("aarav.sharma@student.in", "Aarav Sharma", "Pass@123", RoleType.INSTITUTE_STUDENT);

        if (sankalp != null && facultyRepository.count() == 0) {
            facultyRepository.save(InstituteFacultyEntity.builder()
                    .instituteId(sankalp.getId())
                    .userId(instTeacher.getId())
                    .subjectSpecialty("Biology")
                    .status("ACTIVE")
                    .build());
        }

        // 5. Enroll Aarav Sharma into Sankalp Science Academy & assign batch tests
        if (sankalp != null && enrollmentRepository.count() == 0) {
            InstituteEnrollmentEntity enrollment = enrollmentRepository.save(InstituteEnrollmentEntity.builder()
                    .instituteId(sankalp.getId())
                    .userId(instStudent.getId())
                    .academicYear("2026-27")
                    .courseName("NEET Repeaters Gold 2027")
                    .status("ACTIVE")
                    .build());

            List<BatchEntity> sankalpBatches = batchRepository.findByInstituteIdAndIsArchivedFalse(sankalp.getId());
            if (!sankalpBatches.isEmpty()) {
                BatchEntity firstBatch = sankalpBatches.get(0);
                batchStudentRepository.save(BatchStudentEntity.builder()
                        .batchId(firstBatch.getId())
                        .enrollmentId(enrollment.getId())
                        .status("ACTIVE")
                        .build());

                if (assignmentRepository.count() == 0) {
                    for (TestEntity t : testRepository.findAll()) {
                        if ("INSTITUTE_ASSIGNED".equals(t.getAccessScope()) || "SHARED_PLATFORM".equals(t.getAccessScope())) {
                            assignmentRepository.save(ExamAssignmentEntity.builder()
                                    .testId(t.getId())
                                    .instituteId(sankalp.getId())
                                    .batchId(firstBatch.getId())
                                    .build());
                        }
                    }
                }
            }
        }

        // 6. Seed External Order & Entitlement for Ananya Deshmukh
        if (externalOrderRepository.count() == 0) {
            List<ExternalProductPlanEntity> products = productRepository.findAll();
            if (!products.isEmpty()) {
                ExternalProductPlanEntity product = products.get(0);
                ExternalOrderEntity order = externalOrderRepository.save(ExternalOrderEntity.builder()
                        .orderNumber("ORD-EXT-9001")
                        .userId(extStudent.getId())
                        .productId(product.getId())
                        .amountInr(product.getPriceInr())
                        .status("PAID")
                        .build());
                entitlementRepository.save(ExamEntitlementEntity.builder()
                        .userId(extStudent.getId())
                        .sourceType("EXTERNAL_ORDER")
                        .sourceId(order.getId())
                        .examCode(product.getExamCode())
                        .attemptLimit(5)
                        .status("ACTIVE")
                        .validUntil(Instant.now().plus(product.getValidityDays(), ChronoUnit.DAYS))
                        .build());
            }
        }

        // 6.5. Seed a PENDING invoice for Sankalp Science Academy so Institute Admin sees "Pay Now" immediately
        if (sankalp != null && invoiceRepository.findByInvoiceNumber("INV-INST-2026-118").isEmpty()) {
            invoiceRepository.save(InstituteInvoiceEntity.builder()
                    .invoiceNumber("INV-INST-2026-118")
                    .instituteId(sankalp.getId())
                    .billingPeriod("Dec 2026 (Per-Student Renewal)")
                    .eligibleStudents(40)
                    .amountInr(new BigDecimal("12000.00"))
                    .status("PENDING")
                    .build());
        }

        // 7. Seed Completed Test Attempts & Answers for Ananya Deshmukh and Aarav Sharma
        if (attemptRepository.count() == 0) {
            List<TestEntity> tests = testRepository.findAll();
            TestEntity demoTest = tests.stream()
                    .filter(t -> "FREE_DEMO".equals(t.getAccessScope()))
                    .findFirst()
                    .orElse(tests.isEmpty() ? null : tests.get(0));
            if (demoTest != null) {
                seedAttemptForUser(extStudent.getId(), demoTest, 1);
                seedAttemptForUser(instStudent.getId(), demoTest, 0);
            }
        }
    }

    private void seedAttemptForUser(Long userId, TestEntity test, int incorrectEveryN) {
        List<TestQuestionEntity> tqs = testQuestionRepository.findByTestIdOrderBySortOrderAsc(test.getId());
        if (tqs.isEmpty()) {
            return;
        }
        int correct = 0;
        int incorrect = 0;
        int unattempted = 0;
        BigDecimal score = BigDecimal.ZERO;
        BigDecimal maxScore = test.getCorrectMarks().multiply(BigDecimal.valueOf(tqs.size()));

        TestAttemptEntity attempt = attemptRepository.save(TestAttemptEntity.builder()
                .testId(test.getId())
                .userId(userId)
                .status("SUBMITTED")
                .startedAt(Instant.now().minus(35, ChronoUnit.MINUTES))
                .submittedAt(Instant.now().minus(12, ChronoUnit.MINUTES))
                .maxScore(maxScore)
                .build());

        for (int i = 0; i < tqs.size(); i++) {
            Long qId = tqs.get(i).getQuestionId();
            QuestionEntity q = questionRepository.findById(qId).orElse(null);
            if (q == null) continue;

            String selected = q.getCorrectOption();
            if (incorrectEveryN > 0 && i == tqs.size() - 1) {
                selected = "A".equals(q.getCorrectOption()) ? "B" : "A";
                incorrect++;
                score = score.add(test.getIncorrectMarks());
            } else {
                correct++;
                score = score.add(test.getCorrectMarks());
            }

            answerRepository.save(StudentAnswerEntity.builder()
                    .attemptId(attempt.getId())
                    .questionId(qId)
                    .selectedOption(selected)
                    .paletteState("ANSWERED")
                    .timeSpentSec(38 + (i * 11))
                    .build());
        }

        attempt.setScore(score);
        attempt.setCorrectCount(correct);
        attempt.setIncorrectCount(incorrect);
        attempt.setUnattemptedCount(unattempted);
        attemptRepository.save(attempt);
    }

    private UserEntity seedUser(String email, String fullName, String rawPassword, RoleType role) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.save(UserEntity.builder()
                        .email(email)
                        .fullName(fullName)
                        .passwordHash(passwordEncoder.encode(rawPassword))
                        .primaryRole(role)
                        .status("ACTIVE")
                        .build()));
    }
}
