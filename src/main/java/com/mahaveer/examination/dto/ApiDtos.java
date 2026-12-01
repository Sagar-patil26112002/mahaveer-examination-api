package com.mahaveer.examination.dto;

import com.mahaveer.examination.entity.RoleType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public class ApiDtos {

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record AuthResponse(
            String token,
            Long userId,
            String fullName,
            String email,
            RoleType role,
            String accountContext,
            Long instituteId
    ) {}

    public record ExternalStudentSignupRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            String phone,
            @NotBlank String password,
            String boardName,
            String classLevel,
            String targetExamCode
    ) {}

    public record InstituteOnboardingRequest(
            @NotBlank String instituteName,
            @NotBlank String city,
            @NotBlank String primaryBranchName,
            @NotBlank String pricingModel,
            @NotBlank String adminFullName,
            @NotBlank @Email String adminEmail,
            String adminPhone,
            @NotBlank String password
    ) {}

    public record InstituteOnboardingResponse(
            Long instituteId,
            String instituteName,
            String status,
            String message
    ) {}

    public record UpdateAccountRequest(@NotBlank @Size(max = 160) String fullName) {}

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 8, max = 72) String newPassword) {
        @Override
        public String toString() { return "ChangePasswordRequest[credentials redacted]"; }
    }

    public record CreateExamTrackRequest(
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank String category,
            String description,
            BigDecimal defaultCorrectMarks,
            BigDecimal defaultIncorrectMarks,
            Integer defaultDurationMinutes,
            List<String> subjects,
            List<Long> subjectIds
    ) {}
}
