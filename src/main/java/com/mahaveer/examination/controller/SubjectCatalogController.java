package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.SubjectEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.SubjectCatalogService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/subjects")
@RequiredArgsConstructor
public class SubjectCatalogController {
    private final SubjectCatalogService catalog;

    public record SubjectName(@NotBlank @Size(max = 120) String name) {}
    public record SubjectUpdate(@NotBlank @Size(max = 120) String name, @NotNull Boolean active) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<SubjectEntity> list() { return catalog.list(false); }

    @GetMapping("/manage")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<SubjectEntity> manage() { return catalog.list(true); }

    @GetMapping("/institute/{instituteId}")
    @PreAuthorize("hasAnyRole('INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<SubjectEntity> listInstitute(@PathVariable Long instituteId,
            @RequestParam(defaultValue = "false") boolean manage,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return catalog.listInstituteSubjects(instituteId, manage, principal);
    }

    @PostMapping("/institute/{instituteId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    public SubjectEntity createInstitute(@PathVariable Long instituteId, @Valid @RequestBody SubjectName request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return catalog.saveInstituteSubject(instituteId, null, request.name(), true, principal);
    }

    @PatchMapping("/institute/{instituteId}/{id}")
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    public SubjectEntity updateInstitute(@PathVariable Long instituteId, @PathVariable Long id,
            @Valid @RequestBody SubjectUpdate request, @AuthenticationPrincipal AuthPrincipal principal) {
        return catalog.saveInstituteSubject(instituteId, id, request.name(), request.active(), principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public SubjectEntity create(@Valid @RequestBody SubjectName request, @AuthenticationPrincipal AuthPrincipal principal) {
        return catalog.save(null, request.name(), true, principal);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public SubjectEntity update(@PathVariable Long id, @Valid @RequestBody SubjectUpdate request,
                                @AuthenticationPrincipal AuthPrincipal principal) {
        return catalog.save(id, request.name(), request.active(), principal);
    }
}
