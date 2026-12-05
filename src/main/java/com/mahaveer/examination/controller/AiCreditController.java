package com.mahaveer.examination.controller;

import com.mahaveer.examination.dto.AiCreditDtos.AccountSettings;
import com.mahaveer.examination.dto.AiCreditDtos.Balance;
import com.mahaveer.examination.dto.AiCreditDtos.Checkout;
import com.mahaveer.examination.dto.AiCreditDtos.Grant;
import com.mahaveer.examination.dto.AiCreditDtos.Operation;
import com.mahaveer.examination.dto.AiCreditDtos.Pack;
import com.mahaveer.examination.dto.AiCreditDtos.Purchase;
import com.mahaveer.examination.dto.AiCreditDtos.PurchaseStatus;
import com.mahaveer.examination.dto.AiCreditDtos.VerifyPurchase;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.AiCreditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/institutes/{instituteId}/ai-credits")
@PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
@RequiredArgsConstructor
public class AiCreditController {
    private final AiCreditService credits;

    @GetMapping
    public Balance balance(@PathVariable long instituteId, @AuthenticationPrincipal AuthPrincipal principal) {
        return credits.balance(instituteId, principal);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void configure(@PathVariable long instituteId, @Valid @RequestBody AccountSettings settings,
                          @AuthenticationPrincipal AuthPrincipal principal) {
        credits.configure(instituteId, settings, principal);
    }

    @PostMapping("/grants")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void grant(@PathVariable long instituteId, @Valid @RequestBody Grant grant,
                      @AuthenticationPrincipal AuthPrincipal principal) {
        credits.grant(instituteId, grant, principal);
    }

    @GetMapping("/packs")
    public List<Pack> packs(@PathVariable long instituteId, @AuthenticationPrincipal AuthPrincipal principal) {
        return credits.packs(instituteId, principal);
    }

    @PostMapping("/purchases")
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public Checkout purchase(@PathVariable long instituteId, @Valid @RequestBody Purchase purchase,
                             @AuthenticationPrincipal AuthPrincipal principal) {
        return credits.purchase(instituteId, purchase, principal);
    }

    @PostMapping("/purchases/{requestId}/verify")
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    public PurchaseStatus verifyPurchase(@PathVariable long instituteId, @PathVariable UUID requestId,
            @Valid @RequestBody VerifyPurchase request, @AuthenticationPrincipal AuthPrincipal principal) {
        return credits.verifyPurchase(instituteId, requestId, request, principal);
    }

    @GetMapping("/operations/{requestId}")
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    public Operation operation(@PathVariable long instituteId, @PathVariable UUID requestId,
                               @AuthenticationPrincipal AuthPrincipal principal) {
        return credits.status(instituteId, principal, requestId, null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "AI request not found"));
    }
}
