package com.benchos.api.billing.internal.web;

import com.benchos.api.billing.internal.service.AsaasWebhookService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/webhooks/billing")
public class BillingWebhookController {

    public static final String ASAAS_TOKEN_HEADER = "asaas-access-token";

    private final AsaasWebhookService asaasWebhookService;

    public BillingWebhookController(AsaasWebhookService asaasWebhookService) {
        this.asaasWebhookService = asaasWebhookService;
    }

    @PostMapping("/asaas")
    public ResponseEntity<Map<String, Object>> receiveAsaasWebhook(
            @RequestHeader(value = ASAAS_TOKEN_HEADER, required = false) String accessToken,
            @RequestBody(required = false) String rawPayload
    ) {
        if (!asaasWebhookService.isWebhookTokenConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("received", false, "error", "Asaas webhook token is not configured"));
        }
        if (!asaasWebhookService.isValidWebhookToken(accessToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("received", false, "error", "Invalid webhook access token"));
        }

        AsaasWebhookService.WebhookProcessOutcome outcome = asaasWebhookService.process(rawPayload);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("received", true);
        body.put("status", outcome.status());
        if (outcome.message() != null) {
            body.put("message", outcome.message());
        }
        return ResponseEntity.ok(body);
    }
}
