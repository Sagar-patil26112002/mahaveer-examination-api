package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.ExternalOrderEntity;
import com.mahaveer.examination.entity.ExternalProductPlanEntity;
import com.mahaveer.examination.entity.InstituteInvoiceEntity;
import com.mahaveer.examination.entity.PaymentEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.BillingService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService service;

    @GetMapping("/external/products")
    public List<ExternalProductPlanEntity> listExternalProducts() {
        return service.listExternalProducts();
    }

    @GetMapping("/external/orders/me")
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public List<com.mahaveer.examination.entity.ExternalOrderEntity> myOrders(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listMyExternalOrders(principal.userId());
    }

    @GetMapping("/external/entitlements/me")
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public List<com.mahaveer.examination.entity.ExamEntitlementEntity> myEntitlements(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listMyEntitlements(principal.userId());
    }

    @PostMapping("/external/orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public ExternalOrderEntity createOrder(
            @Valid @RequestBody CreateExternalOrderRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.createExternalOrder(request, principal);
    }

    @PostMapping("/webhooks/payment")
    public PaymentEntity handlePaymentWebhook(@Valid @RequestBody PaymentWebhookRequest request) {
        return service.processExternalPaymentWebhook(request);
    }

    @GetMapping("/admin/invoices")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<InstituteInvoiceEntity> listAllInvoices() {
        return service.listAllInvoices();
    }

    @GetMapping("/admin/external-orders")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<com.mahaveer.examination.entity.ExternalOrderEntity> listAllExternalOrders() {
        return service.listAllExternalOrders();
    }

    @GetMapping("/gateway/public-config")
    @PreAuthorize("isAuthenticated()")
    public java.util.Map<String, Object> publicGatewayConfig() {
        return service.getPublicGatewayConfig();
    }

    @GetMapping("/admin/gateway-config")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public java.util.Map<String, Object> adminGatewayConfig() {
        return service.getAdminGatewayConfig();
    }

    @PutMapping("/admin/gateway-config")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public java.util.Map<String, Object> updateGatewayConfig(
            @Valid @RequestBody UpdateGatewayConfigRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.updateGatewayConfig(request, principal);
    }

    @PostMapping("/external/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public java.util.Map<String, Object> initiateCheckout(
            @Valid @RequestBody CreateExternalOrderRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.initiateExternalCheckout(request, principal);
    }

    @PostMapping("/external/verify")
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public PaymentEntity verifyCheckout(@Valid @RequestBody VerifyGatewayPaymentRequest request) {
        return service.verifyExternalGatewayPayment(request);
    }

    @PostMapping("/webhooks/razorpay")
    public PaymentEntity handleSignedWebhook(
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @Valid @RequestBody PaymentWebhookRequest request
    ) {
        String canonical = request.orderNumber() + "|" + request.gatewayRef() + "|" + request.status();
        if (!service.verifyWebhookSignature(canonical, signature)) {
            throw new org.springframework.security.access.AccessDeniedException("Invalid webhook signature");
        }
        return service.processExternalPaymentWebhook(request);
    }

    @GetMapping("/institutes/{instituteId}/invoices")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public List<InstituteInvoiceEntity> listInvoices(@PathVariable Long instituteId) {
        return service.listInstituteInvoices(instituteId);
    }

    @PostMapping("/institutes/{instituteId}/invoices/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public InstituteInvoiceEntity generateInvoice(
            @PathVariable Long instituteId,
            @Valid @RequestBody GenerateInstituteInvoiceRequest request
    ) {
        return service.generateInstituteInvoice(instituteId, request);
    }

    @PostMapping("/institutes/{instituteId}/invoices/{invoiceNumber}/checkout")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public java.util.Map<String, Object> initiateInvoiceCheckout(
            @PathVariable Long instituteId,
            @PathVariable String invoiceNumber
    ) {
        return service.initiateInstituteInvoiceCheckout(instituteId, invoiceNumber);
    }

    @PostMapping("/institutes/{instituteId}/invoices/{invoiceNumber}/verify")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public InstituteInvoiceEntity verifyInvoicePayment(
            @PathVariable Long instituteId,
            @PathVariable String invoiceNumber,
            @Valid @RequestBody VerifyGatewayPaymentRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.verifyInstituteInvoicePayment(instituteId, invoiceNumber, request, principal);
    }
}
