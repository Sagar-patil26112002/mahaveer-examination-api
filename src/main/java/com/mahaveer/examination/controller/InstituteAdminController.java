package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.AuditLogEntity;
import com.mahaveer.examination.entity.InstituteEntity;
import com.mahaveer.examination.repository.AuditLogRepository;
import com.mahaveer.examination.repository.InstituteRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/institutes")
@RequiredArgsConstructor
public class InstituteAdminController {

    private final InstituteRepository instituteRepository;
    private final AuditLogRepository auditLogRepository;

    @GetMapping
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<InstituteEntity> listAll() {
        return instituteRepository.findAll();
    }

    @GetMapping("/pending")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<InstituteEntity> listPending() {
        return instituteRepository.findByStatusOrderByCreatedAtDesc("PENDING_VERIFICATION");
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    @Transactional
    public InstituteEntity approveInstitute(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        InstituteEntity inst = instituteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Institute not found: " + id));
        inst.setStatus("ACTIVE");
        InstituteEntity saved = instituteRepository.save(inst);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole("PLATFORM_ADMIN")
                .actionType("INSTITUTE_APPROVED")
                .scope("Institute")
                .detail("Activated institute ID " + id + " (" + saved.getName() + ")")
                .build());
        return saved;
    }

    @PostMapping("/{id}/suspend")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    @Transactional
    public InstituteEntity suspendInstitute(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        InstituteEntity inst = instituteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Institute not found: " + id));
        inst.setStatus("SUSPENDED");
        InstituteEntity saved = instituteRepository.save(inst);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole("PLATFORM_ADMIN")
                .actionType("INSTITUTE_SUSPENDED")
                .scope("Institute")
                .detail("Suspended institute ID " + id + " (" + saved.getName() + ")")
                .build());
        return saved;
    }
}
