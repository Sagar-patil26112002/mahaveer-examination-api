package com.mahaveer.examination.controller;

import com.mahaveer.examination.dto.AiCreditDtos.PackRequest;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.AiCreditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/ai-credits/packs")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@RequiredArgsConstructor
public class AiCreditAdminController {
    private final AiCreditService credits;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void create(@Valid @RequestBody PackRequest request, @AuthenticationPrincipal AuthPrincipal principal) {
        credits.createPack(request, principal);
    }

    @PutMapping("/{packId}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable long packId, @AuthenticationPrincipal AuthPrincipal principal) {
        credits.archivePack(packId, principal);
    }
}
