package com.mahaveer.examination.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.List;
import java.util.Map;

public class PhaseDtos {

    // Phase 3: Institute Batches & Students
    public record UpdateInstituteProfileRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 120) String city
    ) {}

    public record CreateBatchRequest(
            @NotBlank String name,
            @NotBlank String targetExamCode,
            @NotBlank String academicYear,
            Long branchId,
            Integer seatCap
    ) {}

    public record EnrollStudentRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            String phone,
            @NotBlank String academicYear,
            Long batchId,
            String password
    ) {}

    public record RegisterFacultyRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            String phone,
            @NotBlank String password,
            String subjectSpecialty
    ) {}

    public record BulkStudentRow(
            String fullName,
            String email,
            String phone,
            String academicYear,
            Long batchId,
            String password
    ) {}

    public record BulkImportReport(
            int importedCount,
            int linkedExistingCount,
            int skippedCount,
            List<String> errors
    ) {}

    // Phase 4: Question Bank
    public record QuestionMappingDto(
            @NotBlank String boardName,
            @NotBlank String classLevel,
            @NotBlank String examCode
    ) {}

    public record CreateQuestionRequest(
            @NotBlank String code,
            String subjectName,
            Long subjectId,
            @NotBlank String classLevel,
            @NotBlank String chapter,
            @NotBlank String topic,
            @NotBlank String difficulty,
            boolean isPyq,
            Boolean practiceOnly,
            Boolean keepChoiceOrder,
            String pyqTag,
            String sourceRef,
            @NotBlank String stem,
            @NotEmpty Map<String, String> options,
            @NotBlank String correctOption,
            @NotBlank String explanation,
            List<QuestionMappingDto> mappings
    ) {}

    public record UpdateQaStatusRequest(@NotBlank String qaStatus) {}

    // Phase 5 & 6: Exam Engine & Entitlements
    public record CreateTestRequest(
            @NotBlank String title,
            String subtitle,
            @NotBlank String examCode,
            @NotBlank String category,
            @NotNull @Positive Integer durationMinutes,
            BigDecimal correctMarks,
            BigDecimal incorrectMarks,
            @NotBlank String accessScope,
            BigDecimal priceInr,
            Integer attemptLimit,
            Long ownerInstituteId,
            @NotEmpty List<Long> questionIds,
            Instant opensAt,
            Instant closesAt,
            Instant releaseScoresAt,
            Instant releaseSolutionsAt,
            Boolean shuffleQuestions,
            Boolean shuffleChoices,
            Boolean recordActivity,
            Boolean strictMode
    ) {}

    public record AssignTestRequest(
            @NotNull Long testId,
            Long batchId
    ) {}

    public record StartAttemptResponse(
            Long attemptId,
            Long testId,
            String title,
            Integer durationMinutes,
            Instant expiresAt,
            List<QuestionPayload> questions,
            List<SubmitAnswerItem> savedAnswers,
            boolean recordActivity,
            boolean strictMode,
            int strictViolations,
            int violationLimit
    ) {}

    public record QuestionPayload(
            Long questionId,
            String code,
            String stem,
            String subject,
            Long subjectId,
            boolean instituteSubject,
            String chapter,
            String difficulty,
            String pyqTag,
            Map<String, String> options
    ) {}

    public record AttemptStatusResponse(String status, Instant submittedAt, Instant releaseScoresAt,
                                        boolean resultsAvailable, boolean endedByViolationLimit) {}

    public record StaffAttemptRow(Long id, String student, String test, Long batchId, String batch, String status,
                                  Instant startedAt, Instant submittedAt,
                                  Instant lastSavedAt, BigDecimal score, BigDecimal maxScore,
                                  Integer correctCount, Integer incorrectCount,
                                  int strictViolations, boolean endedByViolationLimit,
                                  List<ExamActivity> activity) {}

    public record ExamActivity(String type, Instant recordedAt) {}
    public record RecordExamActivityRequest(@NotBlank String type, UUID eventId) {}

    public record ExamActivityResult(int strictViolations, boolean endedByViolationLimit) {}

    public record TopicAccuracy(Long subjectId, String subject, boolean instituteSubject, String topic, int correct, int answered) {}

    public record StaffAttemptReport(List<StaffAttemptRow> attempts, List<TopicAccuracy> topics, boolean limited) {}

    public record MonthlyRevenue(String month, BigDecimal instituteInr, BigDecimal externalInr) {}

    public record SubmitAnswerItem(
            @NotNull Long questionId,
            String selectedOption,
            String paletteState,
            Integer timeSpentSec
    ) {}

    public record SubmitAttemptRequest(@NotNull List<@Valid SubmitAnswerItem> answers) {}

    public record SubmitAttemptResponse(
            Long attemptId,
            BigDecimal score,
            BigDecimal maxScore,
            Integer correctCount,
            Integer incorrectCount,
            Integer unattemptedCount
    ) {}

    // Phase 7 & 8: Billing & Webhooks
    public record CreateExternalProductRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank String productType,
            @NotBlank @Size(max = 60) String examCode,
            @NotNull @DecimalMin("1.00")
            @Digits(integer = 10, fraction = 2) BigDecimal priceInr,
            @NotNull @Min(1) @Max(3650) Integer validityDays
    ) {}

    public record CreateExternalOrderRequest(@NotNull Long productId) {}

    public record PaymentWebhookRequest(
            @NotBlank String orderNumber,
            @NotBlank String gatewayRef,
            @NotBlank String status
    ) {}

    public record GenerateInstituteInvoiceRequest(
            @NotBlank String billingPeriod,
            @NotNull BigDecimal pricePerStudentInr
    ) {}

    public record UpdateGatewayConfigRequest(
            @NotBlank String provider,
            @NotBlank String mode,
            String keyId,
            String keySecret,
            String webhookSecret,
            Boolean isActive
    ) {}

    public record VerifyGatewayPaymentRequest(
            @NotBlank String orderNumber,
            @NotBlank String gatewayOrderId,
            @NotBlank String gatewayPaymentId,
            String gatewaySignature,
            String status
    ) {}
}
