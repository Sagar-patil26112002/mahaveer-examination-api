package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.InstituteInvoiceEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.InstituteAiCommercialService;
import com.mahaveer.examination.service.InstituteAiPilotService;
import com.mahaveer.examination.service.InstituteAiPilotService.ConnectionRequest;
import com.mahaveer.examination.service.InstituteAiPilotService.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/v1/institutes/{instituteId}/ai-pilot")
@RequiredArgsConstructor
public class InstituteAiPilotController {
    public record SoftwarePrice(@NotNull BigDecimal monthlyFeePaise) {}

    private final InstituteAiPilotService pilot;
    private final InstituteAiCommercialService commercial;

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public Status status(@PathVariable long instituteId, @AuthenticationPrincipal AuthPrincipal principal) {
        return pilot.status(instituteId, principal);
    }

    @PutMapping("/connection")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public void connection(@PathVariable long instituteId, @Valid @RequestBody ConnectionRequest request,
                           @AuthenticationPrincipal AuthPrincipal principal) {
        pilot.saveConnection(instituteId, request, principal);
    }

    @PutMapping("/software-price")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public void price(@PathVariable long instituteId, @Valid @RequestBody SoftwarePrice request,
                      @AuthenticationPrincipal AuthPrincipal principal) {
        long paise;
        try {
            paise = request.monthlyFeePaise().longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Enter the monthly software price in whole paise");
        }
        commercial.savePrice(instituteId, paise, principal);
    }

    @PutMapping("/invoices/{billingMonth}")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public InstituteInvoiceEntity issueInvoice(@PathVariable long instituteId, @PathVariable String billingMonth,
                                               @AuthenticationPrincipal AuthPrincipal principal) {
        if (!billingMonth.matches("[1-9][0-9]{3}-[0-9]{2}")) {
            throw new IllegalArgumentException("Enter a billing month in YYYY-MM format");
        }
        try {
            return commercial.issueInvoice(instituteId, YearMonth.parse(billingMonth), principal);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Enter a valid billing month");
        }
    }
}
