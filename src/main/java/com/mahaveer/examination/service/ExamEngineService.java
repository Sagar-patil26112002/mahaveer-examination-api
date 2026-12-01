package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ExamEngineService {

    private final InstituteOperationsService instituteOperationsService;
    private final UserRepository userRepository;
    private final InstituteFacultyRepository facultyRepository;
    private final InstituteRepository instituteRepository;
    private final BatchRepository batchRepository;
    private final SubjectRepository subjectRepository;
    private final TestRepository testRepository;
    private final TestQuestionRepository testQuestionRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final ExamEntitlementRepository entitlementRepository;
    private final ExamAssignmentRepository assignmentRepository;
    private final InstituteEnrollmentRepository enrollmentRepository;
    private final BatchStudentRepository batchStudentRepository;
    private final TestAttemptRepository attemptRepository;
    private final StudentAnswerRepository answerRepository;
    private final AuditLogRepository auditLogRepository;

    public List<Map<String, Object>> listTests(AuthPrincipal principal) {
        RoleType role = principal.role();
        List<InstituteEnrollmentEntity> enrollments = role == RoleType.INSTITUTE_STUDENT
                ? activeEnrollments(principal.userId()) : List.of();
        Set<Long> staffInstitutes = staffInstituteIds(principal);
        List<Map<String, Object>> out = new ArrayList<>();
        for (TestEntity t : testRepository.findAll()) {
            List<ExamAssignmentEntity> assignments = assignmentsForCatalog(t, role, enrollments, staffInstitutes);
            if (assignments == null) continue;
            List<Long> qIds = testQuestionRepository.findByTestIdOrderBySortOrderAsc(t.getId()).stream()
                    .map(TestQuestionEntity::getQuestionId)
                    .toList();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", t.getId());
            row.put("title", t.getTitle());
            row.put("subtitle", t.getSubtitle());
            row.put("examCode", t.getExamCode());
            row.put("category", t.getCategory());
            row.put("durationMinutes", t.getDurationMinutes());
            row.put("correctMarks", t.getCorrectMarks());
            row.put("incorrectMarks", t.getIncorrectMarks());
            row.put("unattemptedMarks", t.getUnattemptedMarks());
            row.put("accessScope", t.getAccessScope());
            row.put("priceInr", t.getPriceInr());
            row.put("attemptLimit", t.getAttemptLimit());
            List<Long> assignedBatchIds = assignments.stream()
                    .map(ExamAssignmentEntity::getBatchId)
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .toList();
            row.put("questionIds", qIds);
            row.put("assignedBatchIds", assignedBatchIds);
            out.add(row);
        }
        return out;
    }

    private List<ExamAssignmentEntity> assignmentsForCatalog(TestEntity test, RoleType role,
            List<InstituteEnrollmentEntity> enrollments, Set<Long> staffInstitutes) {
        if (role == RoleType.PLATFORM_ADMIN) return assignmentRepository.findByTestId(test.getId());

        String scope = test.getAccessScope();
        Long owner = test.getOwnerInstituteId();
        boolean publicDemo = owner == null && "FREE_DEMO".equals(scope);
        boolean shared = owner == null && "SHARED_PLATFORM".equals(scope);
        if (role == RoleType.EXTERNAL_STUDENT) {
            return publicDemo || shared || (owner == null && "EXTERNAL_PAID".equals(scope)) ? List.of() : null;
        }
        if (role == RoleType.INSTITUTE_STUDENT) {
            if (publicDemo || (shared && !enrollments.isEmpty())) return List.of();
            if (!"INSTITUTE_ASSIGNED".equals(scope)) return null;
            return matchingAssignment(test, enrollments).map(List::of).orElse(null);
        }
        if (owner != null && !staffInstitutes.contains(owner)) return null;
        List<ExamAssignmentEntity> scopedAssignments = assignmentRepository.findByTestId(test.getId()).stream()
                .filter(assignment -> staffInstitutes.contains(assignment.getInstituteId())).toList();
        if (owner == null && !publicDemo && !shared
                && (!"INSTITUTE_ASSIGNED".equals(scope) || scopedAssignments.isEmpty())) return null;
        return scopedAssignments;
    }

    private Set<Long> staffInstituteIds(AuthPrincipal principal) {
        if (principal.role() == RoleType.INSTITUTE_ADMIN) {
            return instituteRepository.findByPrimaryAdminUserIdAndStatus(principal.userId(), "ACTIVE").stream()
                    .map(InstituteEntity::getId).collect(Collectors.toSet());
        }
        if (principal.role() != RoleType.INSTITUTE_TEACHER) return Set.of();

        var instituteIds = facultyRepository.findByUserIdAndStatus(principal.userId(), "ACTIVE").stream()
                .map(InstituteFacultyEntity::getInstituteId).toList();
        return instituteRepository.findAllById(instituteIds).stream()
                .filter(institute -> "ACTIVE".equals(institute.getStatus()))
                .map(InstituteEntity::getId).collect(Collectors.toSet());
    }

    private List<InstituteEnrollmentEntity> activeEnrollments(Long userId) {
        return enrollmentRepository.findByUserIdAndStatus(userId, "ACTIVE").stream()
                .filter(enrollment -> instituteRepository.findById(enrollment.getInstituteId())
                        .filter(institute -> "ACTIVE".equals(institute.getStatus())).isPresent())
                .toList();
    }

    private java.util.Optional<ExamAssignmentEntity> matchingAssignment(TestEntity test,
            List<InstituteEnrollmentEntity> enrollments) {
        return enrollments.stream()
                .filter(enrollment -> test.getOwnerInstituteId() == null
                        || test.getOwnerInstituteId().equals(enrollment.getInstituteId()))
                .flatMap(enrollment -> assignmentRepository.findByTestIdAndInstituteId(test.getId(), enrollment.getInstituteId())
                        .stream().filter(assignment -> assignment.getBatchId() == null || batchStudentRepository
                                .existsByBatchIdAndEnrollmentId(assignment.getBatchId(), enrollment.getId())))
                .findFirst();
    }

    public List<Map<String, Object>> listMyAttempts(Long userId) {
        List<TestAttemptEntity> attempts = attemptRepository.findByUserIdOrderByStartedAtDesc(userId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (TestAttemptEntity a : attempts) {
            if (!"SUBMITTED".equals(a.getStatus())) continue;
            TestEntity test = testRepository.findById(a.getTestId()).orElse(null);
            List<StudentAnswerEntity> answers = answerRepository.findByAttemptId(a.getId());
            int totalTimeSec = answers.stream()
                    .mapToInt(ans -> ans.getTimeSpentSec() != null ? ans.getTimeSpentSec() : 0)
                    .sum();
            List<Map<String, Object>> records = new ArrayList<>();
            for (StudentAnswerEntity ans : answers) {
                Map<String, Object> rec = new LinkedHashMap<>();
                rec.put("questionId", ans.getQuestionId());
                rec.put("selectedOption", ans.getSelectedOption());
                rec.put("paletteState", ans.getPaletteState());
                rec.put("timeSpentSec", ans.getTimeSpentSec());
                questionRepository.findById(ans.getQuestionId()).ifPresent(question -> {
                    Map<String, Object> review = new LinkedHashMap<>();
                    review.put("id", question.getId());
                    review.put("subject", subjectName(question));
                    review.put("chapter", question.getChapter());
                    review.put("stem", question.getStem());
                    review.put("correctOption", question.getCorrectOption());
                    review.put("explanation", question.getExplanation());
                    rec.put("review", review);
                });
                records.add(rec);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", a.getId());
            row.put("testId", a.getTestId());
            row.put("testTitle", test != null ? test.getTitle() : "Test #" + a.getTestId());
            row.put("examCode", test != null ? test.getExamCode() : "NEET");
            row.put("status", a.getStatus());
            row.put("score", a.getScore());
            row.put("maxScore", a.getMaxScore());
            row.put("correctCount", a.getCorrectCount());
            row.put("incorrectCount", a.getIncorrectCount());
            row.put("unattemptedCount", a.getUnattemptedCount());
            row.put("startedAt", a.getStartedAt());
            row.put("submittedAt", a.getSubmittedAt());
            row.put("totalTimeSec", totalTimeSec);
            row.put("records", records);
            out.add(row);
        }
        return out;
    }

    private String subjectName(QuestionEntity question) {
        return subjectRepository.findById(question.getSubjectId()).map(SubjectEntity::getName).orElse("General");
    }

    @Transactional
    public TestEntity createTest(CreateTestRequest req, AuthPrincipal principal) {
        String scope = req.accessScope().trim().toUpperCase(java.util.Locale.ROOT);
        if (principal.role() != RoleType.PLATFORM_ADMIN
                && (req.ownerInstituteId() == null || !"INSTITUTE_ASSIGNED".equals(scope))) {
            throw new AccessDeniedException("Institute staff can create only institute-assigned tests");
        }
        if (req.ownerInstituteId() != null) {
            instituteOperationsService.requireActiveInstituteAccess(req.ownerInstituteId(), principal);
        }
        var questions = questionRepository.findAllById(req.questionIds());
        if (questions.size() != req.questionIds().size()
                || questions.stream().anyMatch(q -> q.isPracticeOnly() || !"PUBLISHED".equals(q.getQaStatus()))) {
            throw new IllegalArgumentException("Select distinct published exam questions");
        }
        TestEntity test = testRepository.save(TestEntity.builder()
                .title(req.title().trim())
                .subtitle(req.subtitle())
                .examCode(req.examCode().trim().toUpperCase())
                .category(req.category().trim())
                .durationMinutes(req.durationMinutes())
                .correctMarks(req.correctMarks() != null ? req.correctMarks() : new BigDecimal("4.00"))
                .incorrectMarks(req.incorrectMarks() != null ? req.incorrectMarks() : new BigDecimal("-1.00"))
                .accessScope(scope)
                .priceInr(req.priceInr())
                .attemptLimit(req.attemptLimit() != null ? req.attemptLimit() : 1)
                .ownerInstituteId(req.ownerInstituteId())
                .createdByUserId(principal != null ? principal.userId() : null)
                .build());

        for (int i = 0; i < req.questionIds().size(); i++) {
            testQuestionRepository.save(TestQuestionEntity.builder()
                    .testId(test.getId())
                    .questionId(req.questionIds().get(i))
                    .sortOrder(i + 1)
                    .build());
        }
        return test;
    }

    @Transactional
    public ExamAssignmentEntity assignTestToBatch(Long instituteId, AssignTestRequest req, AuthPrincipal principal) {
        instituteOperationsService.requireActiveInstituteAccess(instituteId, principal);
        if (principal.role() == RoleType.INSTITUTE_TEACHER && req.batchId() == null) {
            throw new AccessDeniedException("Choose a batch assigned to you");
        }
        if (req.batchId() != null) {
            batchRepository.findById(req.batchId())
                    .filter(batch -> instituteId.equals(batch.getInstituteId()) && !Boolean.TRUE.equals(batch.getIsArchived()))
                    .filter(batch -> principal.role() != RoleType.INSTITUTE_TEACHER
                            || principal.userId().equals(batch.getTeacherUserId()))
                    .orElseThrow(() -> new AccessDeniedException("Batch is outside your assignment scope"));
        }
        TestEntity test = testRepository.findById(req.testId())
                .orElseThrow(() -> new IllegalArgumentException("Test not found"));
        Long owner = test.getOwnerInstituteId();
        boolean shared = "SHARED_PLATFORM".equals(test.getAccessScope()) || "FREE_DEMO".equals(test.getAccessScope());
        if ((owner != null && !owner.equals(instituteId))
                || (owner == null && !shared && principal.role() != RoleType.PLATFORM_ADMIN)) {
            throw new AccessDeniedException("Test cannot be assigned by this institute");
        }
        return assignmentRepository.save(ExamAssignmentEntity.builder()
                .testId(req.testId())
                .instituteId(instituteId)
                .batchId(req.batchId())
                .build());
    }

    /**
     * Mandatory Server-Side Entitlement Validation (PDF Section 17.1 & ACCESS-01..ACCESS-04).
     */
    @Transactional
    public StartAttemptResponse startAttempt(Long testId, AuthPrincipal principal) {
        // Serialize the count and insert for this student before reading any attempt rows.
        userRepository.findForUpdateById(principal.userId())
                .orElseThrow(() -> new AccessDeniedException("Student account is unavailable"));
        TestEntity test = testRepository.findById(testId)
                .orElseThrow(() -> new IllegalArgumentException("Test not found: " + testId));

        long priorAttempts = attemptRepository.countByUserIdAndTestId(principal.userId(), testId);
        if (priorAttempts >= test.getAttemptLimit()) {
            throw new AccessDeniedException("Attempt limit reached for this test");
        }

        Long entitlementId = null;
        Long assignmentId = null;
        String scope = test.getAccessScope();

        Long owner = test.getOwnerInstituteId();
        if (owner == null && "FREE_DEMO".equals(scope)) {
            // Free catalog tests do not require an entitlement.
        } else if (principal.role() == RoleType.EXTERNAL_STUDENT) {
            if (owner != null || !("EXTERNAL_PAID".equals(scope) || "SHARED_PLATFORM".equals(scope))) {
                throw new AccessDeniedException("This exam is unavailable to external students");
            }
            List<ExamEntitlementEntity> current = entitlementRepository.findCurrentByUserId(principal.userId(), Instant.now());
            entitlementId = current.stream().filter(entitlement -> testId.equals(entitlement.getTestId()))
                    .findFirst()
                    .or(() -> current.stream().filter(entitlement -> entitlement.getTestId() == null
                            && test.getExamCode().equals(entitlement.getExamCode())).findFirst())
                    .map(ExamEntitlementEntity::getId)
                    .orElseThrow(() -> new AccessDeniedException("Purchase or active subscription required to access this test"));
        } else {
            List<InstituteEnrollmentEntity> enrollments = activeEnrollments(principal.userId());
            if ("INSTITUTE_ASSIGNED".equals(scope)) {
                assignmentId = matchingAssignment(test, enrollments).map(ExamAssignmentEntity::getId)
                        .orElseThrow(() -> new AccessDeniedException("An active exam assignment is required"));
            } else if (owner != null || !"SHARED_PLATFORM".equals(scope) || enrollments.isEmpty()) {
                throw new AccessDeniedException("This exam is unavailable for your enrollments");
            }
        }

        Instant startedAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Instant expiresAt = startedAt.plusSeconds(60L * test.getDurationMinutes());
        TestAttemptEntity attempt = attemptRepository.save(TestAttemptEntity.builder()
                .testId(testId)
                .userId(principal.userId())
                .startedAt(startedAt)
                .expiresAt(expiresAt)
                .entitlementId(entitlementId)
                .assignmentId(assignmentId)
                .status("IN_PROGRESS")
                .build());

        List<TestQuestionEntity> tqs = testQuestionRepository.findByTestIdOrderBySortOrderAsc(testId);
        List<QuestionPayload> payloads = new ArrayList<>();
        for (TestQuestionEntity tq : tqs) {
            QuestionEntity q = questionRepository.findById(tq.getQuestionId()).orElseThrow();
            Map<String, String> opts = new LinkedHashMap<>();
            for (QuestionOptionEntity o : optionRepository.findByQuestionIdOrderByOptionKeyAsc(q.getId())) {
                opts.put(o.getOptionKey(), o.getOptionText());
            }
            payloads.add(new QuestionPayload(q.getId(), q.getCode(), q.getStem(), subjectName(q), q.getChapter(), q.getDifficulty(), q.getPyqTag(), opts));
        }

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal.userId())
                .actorRole(principal.role().name())
                .actionType("EXAM_ATTEMPT_STARTED")
                .scope(principal.role() == RoleType.EXTERNAL_STUDENT ? "External" : "Institute")
                .detail("Started attempt " + attempt.getId() + " for test " + testId)
                .build());

        return new StartAttemptResponse(attempt.getId(), test.getId(), test.getTitle(), test.getDurationMinutes(), expiresAt, payloads);
    }

    @Transactional
    public SubmitAttemptResponse submitAttempt(Long attemptId, SubmitAttemptRequest req, AuthPrincipal principal) {
        TestAttemptEntity attempt = attemptRepository.findForUpdateById(attemptId)
                .orElseThrow(() -> new IllegalArgumentException("Attempt not found: " + attemptId));
        if (!attempt.getUserId().equals(principal.userId())) {
            throw new AccessDeniedException("Cannot submit another student's attempt");
        }
        if ("SUBMITTED".equals(attempt.getStatus())) {
            throw new IllegalStateException("Attempt already submitted");
        }

        if (!Instant.now().isBefore(attempt.getExpiresAt())) {
            throw new IllegalStateException("Exam submission deadline has passed");
        }

        TestEntity test = testRepository.findById(attempt.getTestId()).orElseThrow();
        List<TestQuestionEntity> testQuestions = testQuestionRepository.findByTestIdOrderBySortOrderAsc(test.getId());

        int correct = 0;
        int incorrect = 0;
        int unattempted = 0;

        Map<Long, SubmitAnswerItem> answerMap = new LinkedHashMap<>();
        for (SubmitAnswerItem item : req.answers()) {
            answerMap.put(item.questionId(), item);
        }

        for (TestQuestionEntity tq : testQuestions) {
            QuestionEntity q = questionRepository.findById(tq.getQuestionId()).orElseThrow();
            SubmitAnswerItem submitted = answerMap.get(q.getId());
            String chosen = submitted != null && submitted.selectedOption() != null && !submitted.selectedOption().isBlank()
                    ? submitted.selectedOption().trim().toUpperCase()
                    : null;

            if (chosen == null) {
                unattempted++;
            } else if (chosen.equals(q.getCorrectOption())) {
                correct++;
            } else {
                incorrect++;
            }

            answerRepository.save(StudentAnswerEntity.builder()
                    .attemptId(attempt.getId())
                    .questionId(q.getId())
                    .selectedOption(chosen)
                    .paletteState(submitted != null && submitted.paletteState() != null ? submitted.paletteState() : "NOT_VISITED")
                    .timeSpentSec(submitted != null && submitted.timeSpentSec() != null ? submitted.timeSpentSec() : 0)
                    .build());
        }

        BigDecimal score = test.getCorrectMarks().multiply(BigDecimal.valueOf(correct))
                .add(test.getIncorrectMarks().multiply(BigDecimal.valueOf(incorrect)));
        BigDecimal maxScore = test.getCorrectMarks().multiply(BigDecimal.valueOf(testQuestions.size()));

        attempt.setCorrectCount(correct);
        attempt.setIncorrectCount(incorrect);
        attempt.setUnattemptedCount(unattempted);
        attempt.setScore(score);
        attempt.setMaxScore(maxScore);
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAt(Instant.now());
        attemptRepository.save(attempt);

        return new SubmitAttemptResponse(attempt.getId(), score, maxScore, correct, incorrect, unattempted);
    }
}
