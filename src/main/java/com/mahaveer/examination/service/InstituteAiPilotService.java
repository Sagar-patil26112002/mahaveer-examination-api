package com.mahaveer.examination.service;

import com.mahaveer.examination.ai.InstituteAiProvider;
import com.mahaveer.examination.ai.InstituteAiProvider.Connection;
import com.mahaveer.examination.entity.AuditLogEntity;
import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.repository.AuditLogRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InstituteAiPilotService {
    public record ConnectionRequest(
            @NotBlank @Size(max = 40) String provider,
            @NotBlank @Size(max = 80) String projectId,
            @NotBlank @Size(max = 40) String location,
            @NotBlank @Size(max = 200) String serviceAccount,
            @NotBlank @Size(max = 120) String model,
            boolean enabled
    ) {}

    public record Status(boolean available, Connection connection, Long monthlyFeePaise, List<String> providers) {}
    public record Route(long instituteId, Connection connection, InstituteAiProvider provider) {}

    private final JdbcTemplate jdbc;
    private final List<InstituteAiProvider> providers;
    private final InstituteOperationsService institutes;
    private final InstituteAiCommercialService commercial;
    private final AiCreditService credits;
    private final AuditLogRepository audit;

    @Value("${app.ai.institute-pilot-enabled:false}")
    private boolean pilotEnabled;

    public Status status(long instituteId, AuthPrincipal principal) {
        institutes.requireActiveInstituteAccess(instituteId, principal);
        Connection connection = connection(instituteId).orElse(null);
        Long monthlyFee = commercial.monthlyFee(instituteId).orElse(null);
        boolean available = pilotEnabled && connection != null && connection.enabled() && monthlyFee != null;
        if (principal.role() != RoleType.PLATFORM_ADMIN) {
            return new Status(available, null, monthlyFee, List.of());
        }
        return new Status(available, connection, monthlyFee, providers.stream().map(InstituteAiProvider::id).sorted().toList());
    }

    @Transactional
    public void saveConnection(long instituteId, ConnectionRequest request, AuthPrincipal principal) {
        requirePlatformAdmin(principal);
        institutes.requireActiveInstituteAccess(instituteId, principal);
        commercial.lockInstitute(instituteId);
        Connection connection = new Connection(request.provider().strip(), request.projectId().strip(),
                request.location().strip(), request.serviceAccount().strip(), request.model().strip(), request.enabled());
        provider(connection.provider()).validate(connection);
        if (connection.enabled() && credits.isSelectedForUpdate(instituteId)) {
            throw new IllegalStateException("Disable managed credits before enabling institute-owned Google billing");
        }
        if (connection.enabled() && commercial.lockedMonthlyFee(instituteId).isEmpty()) {
            throw new IllegalStateException("Set the agreed monthly software price before enabling the pilot");
        }
        jdbc.update("""
                INSERT INTO institute_ai_connections
                    (institute_id, provider, project_id, location, service_account, model, enabled)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    provider = ?, project_id = ?, location = ?, service_account = ?, model = ?, enabled = ?
                """, instituteId, connection.provider(), connection.projectId(), connection.location(),
                connection.serviceAccount(), connection.model(), connection.enabled(), connection.provider(),
                connection.projectId(), connection.location(), connection.serviceAccount(), connection.model(),
                connection.enabled());
        audit.save(AuditLogEntity.builder().actorUserId(principal.userId()).actorRole(principal.role().name())
                .actionType("INSTITUTE_AI_CONNECTION_UPDATED").scope("AI Settings")
                .detail("Institute " + instituteId + " provider " + connection.provider()
                        + ", project " + connection.projectId() + ", enabled " + connection.enabled())
                .build());
    }

    public Route requireRoute(Long instituteId, AuthPrincipal principal) {
        if (!pilotEnabled || principal.role() != RoleType.INSTITUTE_ADMIN || instituteId == null) {
            throw new AccessDeniedException("Institute AI drafting requires an enabled institute pilot account");
        }
        institutes.requireActiveInstituteAccess(instituteId, principal);
        Connection route = connection(instituteId).filter(Connection::enabled)
                .orElseThrow(() -> new AccessDeniedException("Institute AI drafting is not enabled for this institute"));
        return new Route(instituteId, route, provider(route.provider()));
    }

    static void requirePlatformAdmin(AuthPrincipal principal) {
        if (principal.role() != RoleType.PLATFORM_ADMIN) {
            throw new AccessDeniedException("Only platform admins can manage institute AI pilot settings");
        }
    }

    private InstituteAiProvider provider(String id) {
        return providers.stream().filter(provider -> provider.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported institute AI provider"));
    }

    private Optional<Connection> connection(long instituteId) {
        return jdbc.query("""
                SELECT provider, project_id, location, service_account, model, enabled
                FROM institute_ai_connections WHERE institute_id = ?
                """, (row, index) -> new Connection(row.getString(1), row.getString(2), row.getString(3),
                row.getString(4), row.getString(5), row.getBoolean(6)), instituteId).stream().findFirst();
    }
}
