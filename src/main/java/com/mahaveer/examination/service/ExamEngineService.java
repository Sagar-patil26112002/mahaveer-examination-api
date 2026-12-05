package com.mahaveer.examination.service;

import com.mahaveer.examination.exception.ExamStartConflict;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class ExamEngineService {

    private final InstituteOperationsService instituteOperationsService;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final InstituteFacultyRepository facultyRepository;
    private final InstituteRepository instituteRepository;
    private final BatchRepository batchRepository;
    private final SubjectRepository subjectRepository;
    private final TestRepository testRepository;
    private final TestQuestionRepository testQuestionRepository;
    private final QuestionMappingRepository questionMappings;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final ExamEntitlementRepository entitlementRepository;
    private final ExamAssignmentRepository assignmentRepository;
    private final InstituteEnrollmentRepository enrollmentRepository;
    private final BatchStudentRepository batchStudentRepository;
    private final TestAttemptRepository attemptRepository;
    private final StudentAnswerRepository answerRepository;
    private final AuditLogRepository auditLogRepository;

    private static final int STRICT_VIOLATION_LIMIT = 5;

    public List<Map<String, Object>> listTests(AuthPrincipal principal) {
        RoleType role = principal.role();
        boolean student = role == RoleType.INSTITUTE_STUDENT || role == RoleType.EXTERNAL_STUDENT;
        var attemptsByTest = student ? attemptRepository.findByUserIdOrderByStartedAtDesc(principal.userId()).stream()
                .collect(Collectors.groupingBy(TestAttemptEntity::getTestId)) : Map.<Long, List<TestAttemptEntity>>of();
        Instant now = Instant.now();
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
            row.put("opensAt", t.getOpensAt());
            row.put("closesAt", t.getClosesAt());
            row.put("strictMode", t.isStrictMode());
            row.put("correctMarks", t.getCorrectMarks());
            row.put("incorrectMarks", t.getIncorrectMarks());
            row.put("unattemptedMarks", t.getUnattemptedMarks());
            row.put("accessScope", t.getAccessScope());
            row.put("priceInr", t.getPriceInr());
            row.put("attemptLimit", t.getAttemptLimit());
            if (student) {
                var attempts = attemptsByTest.getOrDefault(t.getId(), List.of());
                row.put("attemptsUsed", attempts.size());
                row.put("canResume", attempts.stream().anyMatch(attempt ->
                        "IN_PROGRESS".equals(attempt.getStatus()) && now.isBefore(attempt.getExpiresAt())));
            }
            List<Long> assignedBatchIds = assignments.stream()
                    .map(ExamAssignmentEntity::getBatchId)
                    .filter(Objects::nonNull)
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
        if (role == RoleType.PLATFORM_ADMIN) {
            return test.getOwnerInstituteId() == null ? assignmentRepository.findByTestId(test.getId()) : null;
        }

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

    private Optional<ExamAssignmentEntity> matchingAssignment(TestEntity test,
            List<InstituteEnrollmentEntity> enrollments) {
        return enrollments.stream()
                .filter(enrollment -> test.getOwnerInstituteId() == null
                        || test.getOwnerInstituteId().equals(enrollment.getInstituteId()))
                .flatMap(enrollment -> assignmentRepository.findByTestIdAndInstituteId(test.getId(), enrollment.getInstituteId())
                        .stream().filter(assignment -> assignment.getBatchId() == null || batchStudentRepository
                                .existsByBatchIdAndEnrollmentId(assignment.getBatchId(), enrollment.getId())))
                .findFirst();
    }

    @Transactional(readOnly = true)
    public StaffAttemptReport reviewAttempts(AuthPrincipal principal, Long instituteId) {
        int limit = 100;
        var page = PageRequest.of(0, limit + 1);
        List<TestAttemptEntity> attempts;
        if (principal.role() == RoleType.PLATFORM_ADMIN && instituteId == null) {
            attempts = attemptRepository.findAllByOrderByStartedAtDesc(page);
        } else {
            Set<Long> institutes = principal.role() == RoleType.PLATFORM_ADMIN
                    ? Set.of(instituteId) : staffInstituteIds(principal);
            if (instituteId != null) institutes = institutes.contains(instituteId) ? Set.of(instituteId) : Set.of();
            if (institutes.isEmpty()) return new StaffAttemptReport(List.of(), List.of(), false);
            boolean teacher = principal.role() == RoleType.INSTITUTE_TEACHER;
            List<Long> batches = teacher ? institutes.stream()
                    .flatMap(id -> instituteOperationsService.listBatches(id, principal).stream())
                    .map(BatchEntity::getId).toList() : List.of(-1L);
            if (batches.isEmpty()) return new StaffAttemptReport(List.of(), List.of(), false);
            attempts = attemptRepository.findStaffAttempts(institutes, teacher, batches, page);
        }
        List<StaffAttemptRow> rows = new ArrayList<>();
        record TopicKey(SubjectLabel subject, String topic) {}
        Map<TopicKey, int[]> totals = new LinkedHashMap<>();
        for (TestAttemptEntity attempt : attempts.stream().limit(limit).toList()) {
            TestEntity test = testRepository.findById(attempt.getTestId()).orElseThrow();
            String name = userRepository.findById(attempt.getUserId()).map(UserEntity::getFullName).orElse("Student");
            Long batchId = attempt.getAssignmentId() == null ? null : assignmentRepository.findById(attempt.getAssignmentId())
                    .map(ExamAssignmentEntity::getBatchId).orElse(null);
            String batch = batchId == null ? null : batchRepository.findById(batchId).map(BatchEntity::getName).orElse(null);
            boolean submitted = "SUBMITTED".equals(attempt.getStatus());
            String status = submitted ? "SUBMITTED" : Instant.now().isBefore(attempt.getExpiresAt()) ? "IN_PROGRESS" : "EXPIRED";
            rows.add(new StaffAttemptRow(attempt.getId(), name, test.getTitle(), batchId, batch, status, attempt.getStartedAt(),
                    attempt.getSubmittedAt(), attempt.getDraftSavedAt(), submitted ? attempt.getScore() : null,
                    submitted ? attempt.getMaxScore() : null, submitted ? attempt.getCorrectCount() : null,
                    submitted ? attempt.getIncorrectCount() : null, attempt.getStrictViolations(),
                    attempt.getStrictViolations() >= STRICT_VIOLATION_LIMIT, recentActivity(attempt.getId())));
            if (submitted) {
                for (StudentAnswerEntity answer : answerRepository.findByAttemptId(attempt.getId())) {
                    if (answer.getSelectedOption() == null) continue;
                    questionRepository.findById(answer.getQuestionId())
                            .filter(question -> question.getOwnerInstituteId() == null
                                    || (principal.role() != RoleType.PLATFORM_ADMIN
                                    && Objects.equals(question.getOwnerInstituteId(), test.getOwnerInstituteId())))
                            .ifPresent(question -> {
                                int[] count = totals.computeIfAbsent(new TopicKey(subjectLabel(question), question.getTopic()), key -> new int[2]);
                                count[1]++;
                                if (answer.getSelectedOption().equals(displayedCorrectOption(test, attempt, question))) count[0]++;
                            });
                }
            }
        }
        var topics = totals.entrySet().stream().map(entry -> {
            var subject = entry.getKey().subject();
            return new TopicAccuracy(subject.id(), subject.name(), subject.instituteSubject(),
                    entry.getKey().topic(), entry.getValue()[0], entry.getValue()[1]);
        }).toList();
        return new StaffAttemptReport(rows, topics, attempts.size() > limit);
    }

    @Transactional(readOnly = true)
    public AttemptStatusResponse attemptStatus(Long attemptId, Long userId) {
        var attempt = attemptRepository.findByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new AccessDeniedException("Attempt is unavailable"));
        var test = testRepository.findById(attempt.getTestId()).orElseThrow();
        boolean submitted = "SUBMITTED".equals(attempt.getStatus());
        return new AttemptStatusResponse(attempt.getStatus(), attempt.getSubmittedAt(), test.getReleaseScoresAt(),
                submitted && released(test.getReleaseScoresAt()),
                attempt.getStrictViolations() >= STRICT_VIOLATION_LIMIT);
    }

    public List<Map<String, Object>> listMyAttempts(Long userId) {
        List<TestAttemptEntity> attempts = attemptRepository.findByUserIdOrderByStartedAtDesc(userId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (TestAttemptEntity a : attempts) {
            if (!"SUBMITTED".equals(a.getStatus())) continue;
            TestEntity test = testRepository.findById(a.getTestId()).orElse(null);
            if (test != null && !released(test.getReleaseScoresAt())) continue;
            boolean showSolutions = test == null || released(test.getReleaseSolutionsAt());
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
                if (showSolutions) questionRepository.findById(ans.getQuestionId()).ifPresent(question -> {
                    Map<String, Object> review = new LinkedHashMap<>();
                    review.put("id", question.getId());
                    SubjectLabel subject = subjectLabel(question);
                    review.put("subject", subject.name());
                    review.put("subjectId", subject.id());
                    review.put("instituteSubject", subject.instituteSubject());
                    review.put("chapter", question.getChapter());
                    review.put("stem", question.getStem());
                    review.put("topic", question.getTopic());
                    review.put("correctOption", test == null ? question.getCorrectOption() : displayedCorrectOption(test, a, question));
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

    private record SubjectLabel(Long id, String name, boolean instituteSubject) {}

    private SubjectLabel subjectLabel(QuestionEntity question) {
        return subjectRepository.findById(question.getSubjectId())
                .map(subject -> new SubjectLabel(subject.getId(), subject.getName(), subject.getOwnerInstituteId() != null))
                .orElseGet(() -> new SubjectLabel(question.getSubjectId(), "General", false));
    }

    private boolean released(Instant releaseAt) {
        return releaseAt == null || !Instant.now().isBefore(releaseAt);
    }

    @Transactional
    public TestEntity createTest(CreateTestRequest req, AuthPrincipal principal) {
        if ((req.opensAt() == null) != (req.closesAt() == null)
                || (req.opensAt() != null && !req.opensAt().isBefore(req.closesAt()))) {
            throw new IllegalArgumentException("Enter a valid exam start and closing time");
        }
        if (req.opensAt() != null && Duration.between(req.opensAt(), req.closesAt())
                .compareTo(Duration.ofMinutes(req.durationMinutes())) < 0) {
            throw new IllegalArgumentException("Exam schedule window must be at least as long as the exam duration");
        }
        boolean strictMode = Boolean.TRUE.equals(req.strictMode());
        Instant solutionsAt = req.releaseSolutionsAt() == null ? req.closesAt() : req.releaseSolutionsAt();
        if (req.closesAt() != null && solutionsAt.isBefore(req.closesAt())) {
            throw new IllegalArgumentException("Solutions cannot be released before the exam closes");
        }
        String scope = req.accessScope().trim().toUpperCase(Locale.ROOT);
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
        if (questions.stream().anyMatch(q -> q.getOwnerInstituteId() != null
                && (principal.role() == RoleType.PLATFORM_ADMIN || !"INSTITUTE_ASSIGNED".equals(scope)
                    || !q.getOwnerInstituteId().equals(req.ownerInstituteId())))) {
            throw new AccessDeniedException("Private questions can only be used in tests owned by their institute");
        }
        var mappings = questionMappings.findByQuestionIdIn(req.questionIds()).stream()
                .collect(Collectors.groupingBy(QuestionMappingEntity::getQuestionId));
        if (questions.stream().anyMatch(question -> mappings.containsKey(question.getId())
                && mappings.get(question.getId()).stream().noneMatch(mapping -> req.examCode().trim().equalsIgnoreCase(mapping.getExamCode())))) {
            throw new IllegalArgumentException("One or more questions are mapped to another exam track");
        }
        TestEntity test = testRepository.save(TestEntity.builder()
                .title(req.title().trim())
                .subtitle(req.subtitle())
                .examCode(req.examCode().trim().toUpperCase())
                .category(req.category().trim())
                .durationMinutes(req.durationMinutes())
                .shuffleQuestions(strictMode || Boolean.TRUE.equals(req.shuffleQuestions()))
                .shuffleChoices(strictMode || Boolean.TRUE.equals(req.shuffleChoices()))
                .recordActivity(strictMode || Boolean.TRUE.equals(req.recordActivity()))
                .strictMode(strictMode)
                .opensAt(req.opensAt())
                .closesAt(req.closesAt())
                .releaseScoresAt(req.releaseScoresAt())
                .releaseSolutionsAt(solutionsAt)
                .correctMarks(req.correctMarks() != null ? req.correctMarks() : new BigDecimal("4.00"))
                .incorrectMarks(req.incorrectMarks() != null ? req.incorrectMarks() : new BigDecimal("-1.00"))
                .accessScope(scope)
                .priceInr(req.priceInr())
                .attemptLimit(strictMode || req.attemptLimit() == null ? 1 : req.attemptLimit())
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
    public StartAttemptResponse startAttempt(Long testId, AuthPrincipal principal, String editor,
                                             boolean takeover, boolean fullscreen) {
        // Serialize the count and insert for this student before reading any attempt rows.
        userRepository.findForUpdateById(principal.userId())
                .orElseThrow(() -> new AccessDeniedException("Student account is unavailable"));
        TestEntity test = testRepository.findById(testId)
                .orElseThrow(() -> new IllegalArgumentException("Test not found: " + testId));

        Instant now = Instant.now();
        if (test.getOpensAt() != null && now.isBefore(test.getOpensAt())) {
            throw new ExamStartConflict(ExamStartConflict.Reason.NOT_OPEN, "The exam has not opened yet");
        }
        if (test.getClosesAt() != null && !now.isBefore(test.getClosesAt())) {
            throw new ExamStartConflict(ExamStartConflict.Reason.CLOSED, "The exam window is closed");
        }

        if (test.isStrictMode() && !fullscreen) {
            throw new ExamStartConflict(ExamStartConflict.Reason.FULLSCREEN_REQUIRED,
                    "Enter fullscreen before starting or resuming this exam");
        }

        var existingAttempt = attemptRepository.findFirstByUserIdAndTestIdAndStatusAndExpiresAtAfterOrderByIdDesc(
                principal.userId(), testId, "IN_PROGRESS", Instant.now());
        if (existingAttempt.isPresent()) {
            TestAttemptEntity attempt = attemptRepository.findForUpdateById(existingAttempt.get().getId()).orElseThrow();
            if ("IN_PROGRESS".equals(attempt.getStatus()) && Instant.now().isBefore(attempt.getExpiresAt())) {
                if (attempt.getEditorId() != null && !editor.equals(attempt.getEditorId()) && !takeover) {
                    throw new ExamStartConflict(ExamStartConflict.Reason.ANOTHER_SESSION, "Exam is open in another session");
                }
                attempt.setEditorId(editor);
                return attemptResponse(test, attempt);
            }
        }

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

        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = startedAt.plusSeconds(60L * test.getDurationMinutes());
        if (test.getClosesAt() != null && test.getClosesAt().isBefore(expiresAt)) expiresAt = test.getClosesAt();
        TestAttemptEntity attempt = attemptRepository.save(TestAttemptEntity.builder()
                .testId(testId)
                .userId(principal.userId())
                .editorId(editor)
                .shuffleSeed(test.isShuffleQuestions() || test.isShuffleChoices() ? ThreadLocalRandom.current().nextLong() : null)
                .startedAt(startedAt)
                .expiresAt(expiresAt)
                .entitlementId(entitlementId)
                .assignmentId(assignmentId)
                .status("IN_PROGRESS")
                .build());

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal.userId())
                .actorRole(principal.role().name())
                .actionType("EXAM_ATTEMPT_STARTED")
                .scope(principal.role() == RoleType.EXTERNAL_STUDENT ? "External" : "Institute")
                .detail("Started attempt " + attempt.getId() + " for test " + testId)
                .build());

        return attemptResponse(test, attempt);
    }

    private StartAttemptResponse attemptResponse(TestEntity test, TestAttemptEntity attempt) {
        List<TestQuestionEntity> tqs = orderedQuestions(test, attempt);
        List<QuestionPayload> payloads = new ArrayList<>();
        for (TestQuestionEntity tq : tqs) {
            QuestionEntity q = questionRepository.findById(tq.getQuestionId()).orElseThrow();
            Map<String, String> opts = new LinkedHashMap<>();
            displayedOptions(test, attempt, q).forEach((key, option) -> opts.put(key, option.getOptionText()));
            SubjectLabel subject = subjectLabel(q);
            payloads.add(new QuestionPayload(q.getId(), q.getCode(), q.getStem(), subject.name(),
                    subject.id(), subject.instituteSubject(), q.getChapter(), q.getDifficulty(), q.getPyqTag(), opts));
        }

        return new StartAttemptResponse(attempt.getId(), test.getId(), test.getTitle(),
                test.getDurationMinutes(), attempt.getExpiresAt(), payloads, draftAnswers(attempt), test.isRecordActivity(),
                test.isStrictMode(), attempt.getStrictViolations(), STRICT_VIOLATION_LIMIT);
    }

    private List<TestQuestionEntity> orderedQuestions(TestEntity test, TestAttemptEntity attempt) {
        var questions = new ArrayList<>(testQuestionRepository.findByTestIdOrderBySortOrderAsc(test.getId()));
        if (attempt.getShuffleSeed() != null && test.isShuffleQuestions()) {
            Collections.shuffle(questions, new Random(attempt.getShuffleSeed()));
        }
        return questions;
    }

    private Map<String, QuestionOptionEntity> displayedOptions(TestEntity test, TestAttemptEntity attempt, QuestionEntity question) {
        var options = new ArrayList<>(optionRepository.findByQuestionIdOrderByOptionKeyAsc(question.getId()));
        var displayed = new LinkedHashMap<String, QuestionOptionEntity>();
        if (attempt.getShuffleSeed() == null || !test.isShuffleChoices() || question.isKeepChoiceOrder()) {
            options.forEach(option -> displayed.put(option.getOptionKey(), option));
            return displayed;
        }
        var keys = options.stream().map(QuestionOptionEntity::getOptionKey).toList();
        Collections.shuffle(options, new Random(attempt.getShuffleSeed() ^ question.getId()));
        for (int index = 0; index < options.size(); index++) displayed.put(keys.get(index), options.get(index));
        return displayed;
    }

    private String displayedCorrectOption(TestEntity test, TestAttemptEntity attempt, QuestionEntity question) {
        if (attempt.getShuffleSeed() == null || !test.isShuffleChoices() || question.isKeepChoiceOrder()) {
            return question.getCorrectOption();
        }
        return displayedOptions(test, attempt, question).entrySet().stream()
                .filter(entry -> entry.getValue().getOptionKey().equals(question.getCorrectOption()))
                .map(Map.Entry::getKey).findFirst().orElse(question.getCorrectOption());
    }

    private List<SubmitAnswerItem> draftAnswers(TestAttemptEntity attempt) {
        return attempt.getDraftAnswers() == null ? List.of() : JSON.readValue(attempt.getDraftAnswers(),
                new TypeReference<List<SubmitAnswerItem>>() {});
    }

    @Transactional
    public void saveDraft(Long attemptId, SubmitAttemptRequest request, AuthPrincipal principal, String editor) {
        TestAttemptEntity attempt = editableAttempt(attemptId, principal, editor);
        if (!"IN_PROGRESS".equals(attempt.getStatus()) || !Instant.now().isBefore(attempt.getExpiresAt())) {
            throw new IllegalStateException("Exam submission deadline has passed");
        }
        Set<Long> questions = testQuestionRepository.findByTestIdOrderBySortOrderAsc(attempt.getTestId()).stream()
                .map(TestQuestionEntity::getQuestionId).collect(Collectors.toSet());
        if (request.answers().size() > questions.size()
                || request.answers().stream().anyMatch(answer -> !questions.contains(answer.questionId()))) {
            throw new IllegalArgumentException("Draft contains invalid questions");
        }
        attempt.setDraftAnswers(JSON.writeValueAsString(request.answers()));
        attempt.setDraftSavedAt(Instant.now());
    }

    @Transactional
    public ExamActivityResult recordActivity(Long id, RecordExamActivityRequest request, AuthPrincipal principal, String editor) {
        String type = request.type();
        if (!Set.of("TAB_HIDDEN", "FULLSCREEN_EXIT", "RECONNECTED").contains(type)) {
            throw new IllegalArgumentException("Unknown exam activity");
        }
        TestAttemptEntity attempt = editableAttempt(id, principal, editor);
        if ("IN_PROGRESS".equals(attempt.getStatus()) && Instant.now().isBefore(attempt.getExpiresAt())) {
            TestEntity test = testRepository.findById(attempt.getTestId()).orElseThrow();
            if (test.isStrictMode() && !"RECONNECTED".equals(type)) {
                recordStrictViolation(attempt, request);
            } else if (test.isRecordActivity()) {
                Integer count = jdbc.queryForObject(
                        "select count(*) from exam_attempt_events where attempt_id = ? and client_event_id is null",
                        Integer.class, id);
                if (count < (test.isStrictMode() ? 5 : 100)) {
                    jdbc.update("insert into exam_attempt_events (attempt_id, event_type) values (?, ?)", id, type);
                }
            }
        }
        int violations = attempt.getStrictViolations();
        return new ExamActivityResult(violations, violations >= STRICT_VIOLATION_LIMIT);
    }

    private void recordStrictViolation(TestAttemptEntity attempt, RecordExamActivityRequest request) {
        if (request.eventId() == null) throw new IllegalArgumentException("Strict Mode requires an event ID");
        String eventId = request.eventId().toString();
        Long id = attempt.getId();
        Integer existing = jdbc.queryForObject("""
                select count(*) from exam_attempt_events where attempt_id = ? and client_event_id = ?
                """, Integer.class, id, eventId);
        if (existing > 0) return;
        jdbc.update("insert into exam_attempt_events (attempt_id, event_type, client_event_id) values (?, ?, ?)",
                id, request.type(), eventId);
        int violations = attempt.getStrictViolations() + 1;
        attempt.setStrictViolations(violations);
        if (violations >= STRICT_VIOLATION_LIMIT) grade(attempt, draftAnswers(attempt));
    }

    private List<ExamActivity> recentActivity(Long id) {
        return jdbc.query("""
                select event_type, recorded_at from exam_attempt_events
                where attempt_id = ? order by id desc limit 12
                """, (row, index) -> new ExamActivity(row.getString(1), row.getTimestamp(2).toInstant()), id);
    }

    private TestAttemptEntity editableAttempt(Long id, AuthPrincipal principal, String editor) {
        TestAttemptEntity attempt = attemptRepository.findForUpdateById(id)
                .orElseThrow(() -> new IllegalArgumentException("Attempt not found"));
        if (!attempt.getUserId().equals(principal.userId())) {
            throw new AccessDeniedException("Attempt belongs to another student");
        }
        if (!editor.equals(attempt.getEditorId())) {
            throw new IllegalStateException("Exam editing moved to another session");
        }
        return attempt;
    }

    @Transactional
    public void finalizeExpiredAttempt(Long id) {
        attemptRepository.findForUpdateById(id)
                .filter(attempt -> "IN_PROGRESS".equals(attempt.getStatus()) && !Instant.now().isBefore(attempt.getExpiresAt()))
                .ifPresent(attempt -> grade(attempt, draftAnswers(attempt)));
    }

    @Transactional
    public SubmitAttemptResponse submitAttempt(Long attemptId, SubmitAttemptRequest req, AuthPrincipal principal, String editor) {
        TestAttemptEntity attempt = editableAttempt(attemptId, principal, editor);
        if (!"IN_PROGRESS".equals(attempt.getStatus()) || !Instant.now().isBefore(attempt.getExpiresAt())) {
            throw new IllegalStateException("Exam submission deadline has passed or the exam was submitted");
        }
        return grade(attempt, req.answers());
    }

    private SubmitAttemptResponse grade(TestAttemptEntity attempt, List<SubmitAnswerItem> answers) {
        TestEntity test = testRepository.findById(attempt.getTestId()).orElseThrow();
        List<TestQuestionEntity> testQuestions = orderedQuestions(test, attempt);

        int correct = 0;
        int incorrect = 0;
        int unattempted = 0;

        Map<Long, SubmitAnswerItem> answerMap = new LinkedHashMap<>();
        for (SubmitAnswerItem item : answers) {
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
            } else if (chosen.equals(displayedCorrectOption(test, attempt, q))) {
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
        attempt.setDraftAnswers(null);
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAt(Instant.now());
        attemptRepository.save(attempt);

        if (!released(test.getReleaseScoresAt())) {
            return new SubmitAttemptResponse(attempt.getId(), null, null, null, null, null);
        }
        return new SubmitAttemptResponse(attempt.getId(), score, maxScore, correct, incorrect, unattempted);
    }
}
