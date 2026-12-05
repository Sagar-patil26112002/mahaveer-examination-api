package com.mahaveer.examination.controller;

import com.mahaveer.examination.service.AiCreditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/billing/webhooks/ai-credits-razorpay")
@RequiredArgsConstructor
public class AiCreditWebhookController {
    private final AiCreditService credits;

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void razorpay(@RequestBody byte[] body,
                         @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
                         @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        credits.handleWebhook(body, signature, eventId);
    }
}
