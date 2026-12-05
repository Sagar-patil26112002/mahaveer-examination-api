package com.mahaveer.examination.service;

import com.mahaveer.examination.ai.AiTextGenerator.TokenUsage;
import com.mahaveer.examination.dto.AiUsageDtos.Allowances;
import com.mahaveer.examination.dto.AiUsageDtos.PlatformBudget;
import com.mahaveer.examination.dto.AiUsageDtos.PlatformBudgetRequest;
import com.mahaveer.examination.dto.AiUsageDtos.Feature;
import com.mahaveer.examination.dto.AiUsageDtos.FeatureUsage;
import com.mahaveer.examination.dto.AiUsageDtos.InstituteAllowance;
import com.mahaveer.examination.dto.AiUsageDtos.InstituteUsage;
import com.mahaveer.examination.dto.AiUsageDtos.Totals;
import com.mahaveer.examination.dto.AiUsageDtos.SourceUsage;
import com.mahaveer.examination.dto.AiUsageDtos.UsageReport;
import com.mahaveer.examination.dto.AiUsageDtos.UserUsage;
import com.mahaveer.examination.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AiUsageService {
    public record ProviderBilling(long instituteId, String provider, String projectId, UUID creditOperationId) {
        public ProviderBilling(long instituteId, String provider, String projectId) {
            this(instituteId, provider, projectId, null);
        }
    }
    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final long MAX_ALLOWANCE = 999_999_999_999L;
    private static final String AGGREGATES = """
            COUNT(*) AS requests, COUNT(e.total_tokens) AS metered,
            COALESCE(SUM(e.input_tokens), 0) AS input_tokens,
            COALESCE(SUM(e.output_tokens), 0) AS output_tokens,
            COALESCE(SUM(e.total_tokens), 0) AS total_tokens
            """;
    private static final String USAGE_SCOPE = """
            CASE WHEN i.id IS NOT NULL THEN i.name
                 WHEN e.actor_role = 'PLATFORM_ADMIN' THEN 'Platform staff'
                 WHEN e.actor_role = 'EXTERNAL_STUDENT' THEN 'Independent students'
                 ELSE 'Institute affiliation unavailable' END
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuthPrincipal principal, Feature feature, TokenUsage usage) {
        record(principal, feature, usage, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuthPrincipal principal, Feature feature, TokenUsage usage, ProviderBilling billing) {
        Long instituteId = billing == null ? resolveInstitute(principal) : Long.valueOf(billing.instituteId());
        jdbc.update("""
                INSERT INTO ai_usage_events
                    (user_id, institute_id, actor_role, feature, model, input_tokens, output_tokens, total_tokens,
                     recorded_at, billing_source, provider, provider_project_id, credit_operation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, principal.userId(), instituteId, principal.role().name(), feature.name(), usage.model(),
                usage.inputTokens(), usage.outputTokens(), usage.totalTokens(), Timestamp.from(Instant.now()),
                billing == null || billing.creditOperationId() != null ? "MAHAVEER_PROJECT" : "INSTITUTE_PROJECT",
                billing == null ? null : billing.provider(), billing == null ? null : billing.projectId(),
                billing == null || billing.creditOperationId() == null ? null : billing.creditOperationId().toString());
    }

    private Long resolveInstitute(AuthPrincipal principal) {
        // With multiple active affiliations, a question request has no selected institute to attribute.
        String affiliation = switch (principal.role()) {
            case INSTITUTE_ADMIN -> "FROM institutes i WHERE i.primary_admin_user_id = ? AND i.status = 'ACTIVE'";
            case INSTITUTE_TEACHER -> """
                    FROM institutes i JOIN institute_faculty a ON a.institute_id = i.id
                    WHERE a.user_id = ? AND a.status = 'ACTIVE' AND i.status = 'ACTIVE'
                    """;
            case INSTITUTE_STUDENT -> """
                    FROM institutes i JOIN institute_enrollments a ON a.institute_id = i.id
                    WHERE a.user_id = ? AND a.status = 'ACTIVE' AND i.status = 'ACTIVE'
                    """;
            default -> null;
        };
        return affiliation == null ? null : jdbc.queryForObject(
                "SELECT CASE WHEN COUNT(DISTINCT i.id) = 1 THEN MIN(i.id) END " + affiliation,
                Long.class, principal.userId());
    }

    @Transactional(readOnly = true)
    public UsageReport report(LocalDate from, LocalDate to, Long instituteId, String user, Feature feature) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("Start date must be on or before the end date");
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("from", startOfDay(from))
                .addValue("until", startOfDay(to.plusDays(1)));
        StringBuilder source = new StringBuilder("""
                FROM ai_usage_events e
                JOIN users u ON u.id = e.user_id
                LEFT JOIN institutes i ON i.id = e.institute_id
                WHERE e.recorded_at >= :from AND e.recorded_at < :until
                """);
        if (instituteId != null) {
            source.append(" AND e.institute_id = :institute");
            params.addValue("institute", instituteId);
        }
        if (user != null && !user.isBlank()) {
            source.append(" AND (LOCATE(:user, LOWER(u.full_name)) > 0 OR LOCATE(:user, LOWER(u.email)) > 0)");
            params.addValue("user", user.strip().toLowerCase(Locale.ROOT));
        }
        if (feature != null) {
            source.append(" AND e.feature = :feature");
            params.addValue("feature", feature.name());
        }
        Totals totals = namedJdbc.queryForObject("SELECT " + AGGREGATES + source, params,
                (row, index) -> totals(row));
        List<InstituteUsage> institutes = namedJdbc.query(
                "SELECT e.institute_id, " + USAGE_SCOPE + " AS scope_name, " + AGGREGATES + source
                        + " GROUP BY e.institute_id, " + USAGE_SCOPE
                        + " ORDER BY total_tokens DESC, requests DESC, scope_name, e.institute_id LIMIT 20", params,
                (row, index) -> new InstituteUsage(row.getObject("institute_id", Long.class),
                        row.getString("scope_name"), totals(row)));
        List<UserUsage> users = namedJdbc.query(
                "SELECT u.id, u.full_name, u.email, " + AGGREGATES + source
                        + " GROUP BY u.id, u.full_name, u.email"
                        + " ORDER BY total_tokens DESC, requests DESC, u.id LIMIT 20", params,
                (row, index) -> new UserUsage(row.getLong("id"), row.getString("full_name"),
                        row.getString("email"), totals(row)));
        List<FeatureUsage> features = namedJdbc.query(
                "SELECT e.feature, " + AGGREGATES + source + " GROUP BY e.feature ORDER BY total_tokens DESC, e.feature",
                params, (row, index) -> new FeatureUsage(Feature.valueOf(row.getString("feature")), totals(row)));
        List<SourceUsage> sources = namedJdbc.query(
                "SELECT COALESCE(e.billing_source, 'UNKNOWN') AS source_name, " + AGGREGATES + source
                        + " GROUP BY e.billing_source ORDER BY total_tokens DESC, source_name", params,
                (row, index) -> new SourceUsage(row.getString("source_name"), totals(row)));
        return new UsageReport(totals, institutes, users, features, sources);
    }

    @Transactional(readOnly = true)
    public Allowances allowances() {
        YearMonth month = YearMonth.now(REPORT_ZONE);
        LocalDate start = month.atDay(1);
        List<InstituteAllowance> institutes = jdbc.query("""
                SELECT i.id, i.name, a.monthly_tokens, COALESCE(m.used_tokens, 0) AS used_tokens,
                       COALESCE(m.unmetered, 0) AS unmetered
                FROM institutes i
                LEFT JOIN ai_institute_allowances a ON a.institute_id = i.id
                LEFT JOIN (
                    SELECT institute_id, SUM(total_tokens) AS used_tokens,
                           COUNT(*) - COUNT(total_tokens) AS unmetered
                    FROM ai_usage_events
                    WHERE institute_id IS NOT NULL AND recorded_at >= ? AND recorded_at < ?
                    GROUP BY institute_id
                ) m ON m.institute_id = i.id
                ORDER BY i.name, i.id
                """, (row, index) -> {
            Long limit = row.getObject("monthly_tokens", Long.class);
            long used = row.getLong("used_tokens");
            long unmetered = row.getLong("unmetered");
            Long remaining = limit == null ? null : Math.max(0, limit - used);
            if (unmetered > 0 && remaining != null && remaining > 0) remaining = null;
            return new InstituteAllowance(row.getLong("id"), row.getString("name"), limit, used, remaining, unmetered);
        }, startOfDay(start), startOfDay(month.plusMonths(1).atDay(1)));
        return new Allowances(start, month.atEndOfMonth(), institutes);
    }

    @Transactional
    public void saveAllowance(long instituteId, Long monthlyTokens) {
        if (monthlyTokens != null && (monthlyTokens < 1 || monthlyTokens > MAX_ALLOWANCE)) {
            throw new IllegalArgumentException("Monthly allowance must be between 1 and " + MAX_ALLOWANCE);
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM institutes WHERE id = ?", Long.class, instituteId) == 0) {
            throw new IllegalArgumentException("Institute not found");
        }
        if (monthlyTokens == null) {
            jdbc.update("DELETE FROM ai_institute_allowances WHERE institute_id = ?", instituteId);
        } else {
            jdbc.update("""
                    INSERT INTO ai_institute_allowances (institute_id, monthly_tokens) VALUES (?, ?)
                    ON DUPLICATE KEY UPDATE monthly_tokens = ?
                    """, instituteId, monthlyTokens, monthlyTokens);
        }
    }

    @Transactional(readOnly = true)
    public PlatformBudget platformBudget() {
        YearMonth month = YearMonth.now(REPORT_ZONE);
        LocalDate start = month.atDay(1);
        Long limit = jdbc.query("SELECT token_limit FROM ai_platform_token_budgets WHERE month_start = ?",
                (row, index) -> row.getLong(1), start).stream().findFirst().orElse(0L);
        var usage = jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN billing_source = 'MAHAVEER_PROJECT' THEN total_tokens ELSE 0 END), 0) AS used,
                       COALESCE(SUM(CASE WHEN billing_source = 'MAHAVEER_PROJECT' AND total_tokens IS NULL THEN 1 ELSE 0 END), 0) AS unmetered,
                       COALESCE(SUM(CASE WHEN credit_operation_id IS NOT NULL THEN 1 ELSE 0 END), 0) AS managed
                FROM ai_usage_events WHERE recorded_at >= ? AND recorded_at < ?
                """, startOfDay(start), startOfDay(month.plusMonths(1).atDay(1)));
        long used = ((Number) usage.get("used")).longValue();
        long unmetered = ((Number) usage.get("unmetered")).longValue();
        long managed = ((Number) usage.get("managed")).longValue();
        long instituteProject = jdbc.queryForObject("""
                SELECT COUNT(*) FROM ai_usage_events WHERE billing_source = 'INSTITUTE_PROJECT'
                  AND recorded_at >= ? AND recorded_at < ?
                """, Long.class, startOfDay(start), startOfDay(month.plusMonths(1).atDay(1)));
        return new PlatformBudget(month, limit, used, limit == 0 ? 0 : Math.max(0, limit - used),
                unmetered, managed, instituteProject);
    }

    @Transactional
    public void savePlatformBudget(PlatformBudgetRequest request) {
        if (request.tokenLimit() < 1 || request.tokenLimit() > MAX_ALLOWANCE) {
            throw new IllegalArgumentException("Monthly token budget must be between 1 and " + MAX_ALLOWANCE);
        }
        YearMonth month = YearMonth.now(REPORT_ZONE);
        jdbc.update("""
                INSERT INTO ai_platform_token_budgets (month_start, token_limit) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE token_limit = ?
                """, month.atDay(1), request.tokenLimit(), request.tokenLimit());
    }

    private static Timestamp startOfDay(LocalDate date) {
        return Timestamp.from(date.atStartOfDay(REPORT_ZONE).toInstant());
    }

    private static Totals totals(ResultSet row) throws SQLException {
        return new Totals(row.getLong("requests"), row.getLong("metered"), row.getLong("input_tokens"),
                row.getLong("output_tokens"), row.getLong("total_tokens"));
    }
}
