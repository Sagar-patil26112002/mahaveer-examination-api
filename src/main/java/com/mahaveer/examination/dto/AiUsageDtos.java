package com.mahaveer.examination.dto;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

public final class AiUsageDtos {
    private AiUsageDtos() {}

    public enum Feature { QUESTION_GENERATION, QUESTION_EXPLANATION }

    public record Totals(long requests, long meteredRequests, long inputTokens, long outputTokens, long totalTokens) {}

    public record UserUsage(long userId, String name, String email, Totals usage) {}

    public record InstituteUsage(Long instituteId, String name, Totals usage) {}

    public record FeatureUsage(Feature feature, Totals usage) {}

    public record SourceUsage(String source, Totals usage) {}

    public record UsageReport(Totals totals, List<InstituteUsage> institutes, List<UserUsage> users,
                              List<FeatureUsage> features, List<SourceUsage> sources) {}

    public record AllowanceRequest(Long monthlyTokens) {}

    public record InstituteAllowance(long instituteId, String name, Long monthlyTokens, long usedTokens,
                                     Long remainingTokens, long unmeteredRequests) {}

    public record Allowances(LocalDate monthStart, LocalDate monthEnd, List<InstituteAllowance> institutes) {}

    public record PlatformBudgetRequest(long tokenLimit) {}
    public record PlatformBudget(YearMonth month, long tokenLimit, long usedTokens, long remainingTokens,
                                 long unmeteredRequests, long managedCreditRequests, long instituteProjectRequests) {}
}
