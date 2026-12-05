package com.mahaveer.examination.ai;

import com.mahaveer.examination.dto.AiDtos.AiProgressEvent;
import com.mahaveer.examination.dto.AiDtos.ExplainQuestionResponse;
import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqBatch;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqDraft;
import com.mahaveer.examination.dto.AiDtos.GeneratedQuestionsResponse;
import com.mahaveer.examination.dto.AiUsageDtos.Feature;
import com.mahaveer.examination.dto.PhaseDtos.CreateQuestionRequest;
import com.mahaveer.examination.dto.PhaseDtos.QuestionMappingDto;
import com.mahaveer.examination.entity.AuditLogEntity;
import com.mahaveer.examination.entity.QuestionEntity;
import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.entity.SubjectEntity;
import com.mahaveer.examination.entity.TestAttemptEntity;
import com.mahaveer.examination.entity.TestEntity;
import com.mahaveer.examination.repository.AuditLogRepository;
import com.mahaveer.examination.repository.QuestionRepository;
import com.mahaveer.examination.repository.StudentAnswerRepository;
import com.mahaveer.examination.repository.SubjectRepository;
import com.mahaveer.examination.repository.TestAttemptRepository;
import com.mahaveer.examination.repository.TestRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.AiUsageService;
import com.mahaveer.examination.service.AiUsageService.ProviderBilling;
import com.mahaveer.examination.service.AiCreditService;
import com.mahaveer.examination.service.InstituteAiPilotService;
import com.mahaveer.examination.service.InstituteAiPilotService.Route;
import com.mahaveer.examination.service.QuestionBankService;
import com.mahaveer.examination.service.SubjectCatalogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Orchestrates AI question drafting and student solution explanations while enforcing platform rules.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiWorkflowService {

    private final AiTextGenerator aiTextGenerator;
    private final SubjectCatalogService subjectCatalogService;
    private final QuestionBankService questionBankService;
    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final TestAttemptRepository attemptRepository;
    private final StudentAnswerRepository answerRepository;
    private final TestRepository testRepository;
    private final AuditLogRepository auditLogRepository;
    private final AiUsageService aiUsage;
    private final InstituteAiPilotService institutePilot;
    private final AiCreditService credits;
    private final PlatformTransactionManager transactionManager;

    @Value("${app.ai.student-explanations-enabled:false}")
    private boolean studentAiEnabled;

    public boolean isConfigured() {
        return aiTextGenerator.isConfigured();
    }

    public boolean studentExplanationsEnabled() {
        return studentAiEnabled && isConfigured();
    }

    /**
     * Generates MCQ drafts with AI, reporting live progress at each stage.
     */
    public GeneratedQuestionsResponse generateAndSaveDraftQuestions(
            GenerateQuestionsRequest req,
            AuthPrincipal principal,
            Long instituteId,
            UUID requestId,
            Consumer<AiProgressEvent> onProgress
    ) {
        Route route = null;
        if (instituteId != null && Boolean.TRUE.equals(req.practiceOnly())) {
            throw new IllegalArgumentException("Institute questions are available for institute tests only");
        }
        boolean managed = false;
        String fingerprint = null;
        if (principal.role() == RoleType.PLATFORM_ADMIN) {
            if (instituteId != null) {
                throw new AccessDeniedException("Platform AI cannot bill an institute project");
            }
        } else {
            if (instituteId != null && requestId != null) {
                fingerprint = DigestUtils.md5DigestAsHex(req.toString().getBytes(StandardCharsets.UTF_8));
                var previous = credits.status(instituteId, principal, requestId, fingerprint);
                if (previous.isPresent()) {
                    var operation = previous.get();
                    if (operation.result() != null) return operation.result();
                    throw new IllegalStateException("RESERVED".equals(operation.state())
                            ? "Request is still processing. Check its status."
                            : "This request ended and its credit hold was released. Start a new request.");
                }
            }
            managed = instituteId != null && credits.isSelected(instituteId);
            if (!managed) route = institutePilot.requireRoute(instituteId, principal);
        }
        int requestedCount = req.count() != null ? req.count() : 3;
        onProgress.accept(new AiProgressEvent(
                "PREPARING",
                "Validating subject and curriculum context...",
                0,
                requestedCount,
                List.of()
        ));

        SubjectEntity subject = subjectCatalogService.requireActive(req.subjectId(), null, instituteId);
        if (managed) {
            if (requestId == null) throw new IllegalArgumentException("A request reference is required to use AI credits");
            if (!isConfigured()) throw new IllegalStateException("Mahaveer AI provider is unavailable");
            return generateWithCredits(req, principal, instituteId, requestId, fingerprint, requestedCount, subject, onProgress);
        }
        onProgress.accept(new AiProgressEvent(
                "GENERATING",
                "Generating " + requestedCount + " " + req.difficulty().trim() + " MCQs for " + req.topic().trim() + "...",
                0,
                requestedCount,
                List.of()
        ));

        var billing = route == null ? null : new ProviderBilling(route.instituteId(),
                route.connection().provider(), route.connection().projectId());
        var recordUsage = usageRecorder(principal, Feature.QUESTION_GENERATION, billing);
        var batch = route == null
                ? aiTextGenerator.generateMcqs(subject.getName(), req, recordUsage)
                : route.provider().generate(route.connection(), subject.getName(), req, recordUsage);

        return new TransactionTemplate(transactionManager).execute(status ->
                saveDrafts(req, principal, instituteId, onProgress, subject, batch));
    }

    private GeneratedQuestionsResponse generateWithCredits(GenerateQuestionsRequest req, AuthPrincipal principal,
                                                             long instituteId, UUID requestId, String fingerprint,
                                                             int count, SubjectEntity subject, Consumer<AiProgressEvent> onProgress) {
        credits.reserve(instituteId, principal, requestId, fingerprint, count);
        try {
            onProgress.accept(new AiProgressEvent("GENERATING", "Generating draft MCQs with reserved AI credits",
                    0, count, List.of()));
            var batch = aiTextGenerator.generateMcqs(subject.getName(), req,
                    usageRecorder(principal, Feature.QUESTION_GENERATION,
                            new ProviderBilling(instituteId, null, null, requestId)));
            if (batch.questions().size() != count) {
                throw new IllegalStateException("AI returned a different number of questions. Your credits were released.");
            }
            return new TransactionTemplate(transactionManager).execute(status -> {
                var result = saveDrafts(req, principal, instituteId, onProgress, subject, batch);
                credits.complete(instituteId, requestId, result);
                return result;
            });
        } catch (RuntimeException ex) {
            try {
                credits.release(instituteId, requestId);
            } catch (RuntimeException recoveryError) {
                ex.addSuppressed(recoveryError);
                log.warn("AI credit hold will be reconciled for request {}", requestId, recoveryError);
            }
            throw ex;
        }
    }

    private GeneratedQuestionsResponse saveDrafts(GenerateQuestionsRequest req, AuthPrincipal principal,
                                                  Long instituteId,
                                                  Consumer<AiProgressEvent> onProgress, SubjectEntity subject,
                                                  GeneratedMcqBatch batch) {
        String classLevel = req.classLevel() != null && !req.classLevel().isBlank()
                ? req.classLevel().trim()
                : "Class 12";
        String boardName = req.boardName() != null && !req.boardName().isBlank()
                ? req.boardName().trim()
                : "CBSE";
        List<QuestionMappingDto> mappings = req.examCode() != null && !req.examCode().isBlank()
                ? List.of(new QuestionMappingDto(boardName, classLevel, req.examCode().trim().toUpperCase()))
                : List.of();

        List<Long> ids = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        int totalGenerated = batch.questions().size();
        for (GeneratedMcqDraft draft : batch.questions()) {
            String code = "MCQ-AI-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            String correct = normalizeOption(draft.correctOption());
            CreateQuestionRequest createReq = new CreateQuestionRequest(
                    code,
                    null,
                    subject.getId(),
                    classLevel,
                    req.chapter().trim(),
                    req.topic().trim(),
                    req.difficulty().trim(),
                    false,
                    Boolean.TRUE.equals(req.practiceOnly()),
                    false,
                    null,
                    "AI Generated",
                    draft.stem().trim(),
                    Map.of(
                            "A", safeOption(draft.optionA()),
                            "B", safeOption(draft.optionB()),
                            "C", safeOption(draft.optionC()),
                            "D", safeOption(draft.optionD())
                    ),
                    correct,
                    draft.explanation() != null && !draft.explanation().isBlank()
                            ? draft.explanation().trim()
                            : "Review solution steps before publishing.",
                    mappings
            );
            QuestionEntity saved = questionBankService.createQuestion(createReq, principal, instituteId);
            ids.add(saved.getId());
            codes.add(saved.getCode());
            onProgress.accept(new AiProgressEvent(
                    "SAVING",
                    "Saving draft " + codes.size() + " of " + totalGenerated,
                    codes.size(),
                    totalGenerated,
                    List.of()
            ));
        }

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole(principal != null ? principal.role().name() : "SYSTEM")
                .actionType("AI_QUESTIONS_GENERATED")
                .scope("Content QA")
                .detail("Generated " + ids.size() + " DRAFT MCQs for " + subject.getName() + " / " + req.topic())
                .build());

        return new GeneratedQuestionsResponse(ids.size(), ids, codes);
    }

    /**
     * Explains a question for a student only if it is practice-only or from a released submitted attempt.
     */
    public ExplainQuestionResponse explainQuestionForStudent(Long questionId, String selectedOption, AuthPrincipal principal) {
        if (!studentExplanationsEnabled()) {
            throw new AccessDeniedException("Student AI explanations are disabled");
        }
        TransactionTemplate read = new TransactionTemplate(transactionManager);
        read.setReadOnly(true);
        ExplanationContext context = read.execute(status -> loadExplanationContext(questionId, principal.userId()));
        String explanation = aiTextGenerator.explainQuestion(context.question(), context.subjectName(), selectedOption,
                usageRecorder(principal, Feature.QUESTION_EXPLANATION, null));
        return new ExplainQuestionResponse(questionId, explanation);
    }

    private record ExplanationContext(QuestionEntity question, String subjectName) {}

    private ExplanationContext loadExplanationContext(Long questionId, Long userId) {
        QuestionEntity question = questionRepository.findById(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));

        if (!canStudentViewExplanation(question, userId)) {
            throw new AccessDeniedException("Solutions are not available for this question yet");
        }

        String subjectName = subjectRepository.findById(question.getSubjectId())
                .map(SubjectEntity::getName)
                .orElse("General");
        return new ExplanationContext(question, subjectName);
    }

    private Consumer<AiTextGenerator.TokenUsage> usageRecorder(AuthPrincipal principal, Feature feature, ProviderBilling billing) {
        return usage -> {
            if (principal == null) return;
            try {
                aiUsage.record(principal, feature, usage, billing);
            } catch (DataAccessException | TransactionException ex) {
                log.warn("Could not record AI usage for feature {} and user {}", feature, principal.userId(), ex);
            }
        };
    }

    private boolean canStudentViewExplanation(QuestionEntity question, Long userId) {
        if (question.getOwnerInstituteId() == null && question.isPracticeOnly() && "PUBLISHED".equals(question.getQaStatus())) {
            return true;
        }
        Instant now = Instant.now();
        List<TestAttemptEntity> attempts = attemptRepository.findByUserIdOrderByStartedAtDesc(userId);
        for (TestAttemptEntity attempt : attempts) {
            if (!"SUBMITTED".equals(attempt.getStatus())) {
                continue;
            }
            TestEntity test = testRepository.findById(attempt.getTestId()).orElse(null);
            if (test != null && test.getReleaseSolutionsAt() != null && now.isBefore(test.getReleaseSolutionsAt())) {
                continue;
            }
            boolean inAttempt = answerRepository.findByAttemptId(attempt.getId()).stream()
                    .anyMatch(ans -> question.getId().equals(ans.getQuestionId()));
            if (inAttempt) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeOption(String raw) {
        if (raw == null) return "A";
        String upper = raw.trim().toUpperCase();
        return List.of("A", "B", "C", "D").contains(upper) ? upper : "A";
    }

    private static String safeOption(String raw) {
        return raw != null && !raw.isBlank() ? raw.trim() : "Option";
    }
}
