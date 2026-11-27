package com.benchos.api.billing.internal.entity;

import com.benchos.api.billing.BillingProvider;
import com.benchos.api.shared.id.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "billing_webhook_events")
public class BillingWebhookEvent {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 32)
    private BillingProvider provider;

    @Column(name = "external_event_id", nullable = false, length = 160)
    private String externalEventId;

    @Column(name = "event_type", nullable = false, length = 80)
    private String eventType;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected BillingWebhookEvent() {
    }

    public BillingWebhookEvent(
            BillingProvider provider,
            String externalEventId,
            String eventType,
            String payloadJson,
            String status,
            String errorMessage
    ) {
        this.id = UuidV7Generator.next();
        this.provider = Objects.requireNonNull(provider, "provider is required");
        this.externalEventId = Objects.requireNonNull(externalEventId, "externalEventId is required");
        this.eventType = Objects.requireNonNull(eventType, "eventType is required");
        this.payloadJson = payloadJson != null ? payloadJson : "{}";
        this.status = status != null ? status : "PROCESSED";
        this.errorMessage = errorMessage;
        this.processedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public BillingProvider getProvider() {
        return provider;
    }

    public String getExternalEventId() {
        return externalEventId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public String getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
