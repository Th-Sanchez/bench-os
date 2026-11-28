package com.benchos.api.billing.internal.service;

import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.PlanCode;
import com.benchos.api.billing.SubscriptionStatus;
import com.benchos.api.billing.internal.config.BillingProperties;
import com.benchos.api.billing.internal.entity.BillingWebhookEvent;
import com.benchos.api.billing.internal.entity.TenantSubscription;
import com.benchos.api.billing.internal.repository.BillingWebhookEventRepository;
import com.benchos.api.billing.internal.repository.TenantSubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

@Service
public class AsaasWebhookService {

    private static final Logger log = LoggerFactory.getLogger(AsaasWebhookService.class);
    private static final ZoneId BRAZIL_ZONE = ZoneId.of("America/Sao_Paulo");

    private final BillingProperties billingProperties;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final BillingWebhookEventRepository webhookEventRepository;
    private final BillingEmailService billingEmailService;
    private final ObjectMapper objectMapper;

    public AsaasWebhookService(
            BillingProperties billingProperties,
            TenantSubscriptionRepository subscriptionRepository,
            BillingWebhookEventRepository webhookEventRepository,
            BillingEmailService billingEmailService,
            ObjectMapper objectMapper
    ) {
        this.billingProperties = billingProperties;
        this.subscriptionRepository = subscriptionRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.billingEmailService = billingEmailService;
        this.objectMapper = objectMapper;
    }

    public boolean isWebhookTokenConfigured() {
        String configured = billingProperties.getAsaas().getWebhookToken();
        return configured != null && !configured.isBlank();
    }

    public boolean isValidWebhookToken(String providedToken) {
        String expected = billingProperties.getAsaas().getWebhookToken();
        if (expected == null || expected.isBlank() || providedToken == null || providedToken.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    @Transactional
    public WebhookProcessOutcome process(String rawPayload) {
        JsonNode root = objectMapper.readTree(rawPayload != null && !rawPayload.isBlank() ? rawPayload : "{}");
        String eventType = textOrNull(root, "event");
        if (eventType == null) {
            return new WebhookProcessOutcome("IGNORED", "Missing event field");
        }

        JsonNode payment = root.path("payment");
        JsonNode subscriptionNode = root.path("subscription");

        String externalEventId = resolveEventId(root, eventType, payment, subscriptionNode);
        if (webhookEventRepository.existsByProviderAndExternalEventId(BillingProvider.ASAAS, externalEventId)) {
            log.info("Skipping duplicate Asaas webhook event {} ({})", externalEventId, eventType);
            return new WebhookProcessOutcome("DUPLICATE", "Event already processed");
        }

        String outcomeStatus = "PROCESSED";
        String errorMessage = null;

        try {
            Optional<TenantSubscription> targetSub = resolveTenantSubscription(payment, subscriptionNode);
            if (targetSub.isEmpty()) {
                outcomeStatus = "IGNORED";
                errorMessage = "No matching tenant subscription found";
                log.info("Asaas webhook {} ({}) did not match any local tenant subscription", externalEventId, eventType);
            } else {
                applyEvent(targetSub.get(), eventType, payment, subscriptionNode);
            }
        } catch (Exception ex) {
            log.error("Failed processing Asaas webhook {} ({})", externalEventId, eventType, ex);
            throw ex;
        }

        try {
            webhookEventRepository.saveAndFlush(new BillingWebhookEvent(
                    BillingProvider.ASAAS,
                    externalEventId,
                    eventType,
                    rawPayload,
                    outcomeStatus,
                    errorMessage
            ));
        } catch (DataIntegrityViolationException duplicateRace) {
            log.info("Concurrent duplicate Asaas webhook event {} ignored cleanly", externalEventId);
            return new WebhookProcessOutcome("DUPLICATE", "Event already processed");
        }

        return new WebhookProcessOutcome(outcomeStatus, errorMessage);
    }

    private void applyEvent(
            TenantSubscription sub,
            String eventType,
            JsonNode payment,
            JsonNode subscriptionNode
    ) {
        Instant now = Instant.now();
        String invoiceUrl = textOrNull(payment, "invoiceUrl");

        switch (eventType) {
            case "PAYMENT_RECEIVED", "PAYMENT_CONFIRMED" -> {
                boolean wasNotActive = sub.getStatus() != SubscriptionStatus.ACTIVE || sub.getPendingPlanCode() != null;
                PlanCode plan = resolveActivatedPlan(sub, payment, subscriptionNode);
                Instant periodEnd = resolvePeriodEnd(payment, now);
                String customerId = textOrNull(payment, "customer");
                String subscriptionId = textOrNull(payment, "subscription");
                sub.activatePlan(
                        plan,
                        now,
                        periodEnd,
                        BillingProvider.ASAAS,
                        customerId,
                        subscriptionId,
                        invoiceUrl,
                        now
                );
                subscriptionRepository.save(sub);
                log.info("Activated BenchOS subscription for tenant={} plan={} periodEnd={}",
                        sub.getTenantId(), plan, periodEnd);
                if (wasNotActive) {
                    billingEmailService.sendSubscriptionActivatedEmail(sub.getTenantId(), plan);
                }
            }
            case "PAYMENT_CREATED" -> {
                sub.updateLatestInvoiceUrl(invoiceUrl, now);
                subscriptionRepository.save(sub);
            }
            case "PAYMENT_OVERDUE" -> {
                if (!sub.isBillingExempt()) {
                    Instant graceEnds = now.plus(Duration.ofDays(billingProperties.getGracePeriodDays()));
                    sub.markPastDue(graceEnds, invoiceUrl, now);
                    subscriptionRepository.save(sub);
                    log.warn("Marked subscription PAST_DUE for tenant={} graceEnds={}",
                            sub.getTenantId(), graceEnds);
                    billingEmailService.sendPaymentOverdueEmail(
                            sub.getTenantId(),
                            sub.getLatestInvoiceUrl(),
                            billingProperties.getGracePeriodDays()
                    );
                }
            }
            case "SUBSCRIPTION_DELETED", "SUBSCRIPTION_INACTIVATED" -> {
                if (!sub.isBillingExempt() && sub.getStatus() != SubscriptionStatus.EXPIRED) {
                    sub.markCanceled(now);
                    subscriptionRepository.save(sub);
                    log.info("Marked subscription CANCELED from Asaas webhook for tenant={}", sub.getTenantId());
                }
            }
            default -> log.debug("Ignoring unhandled Asaas webhook event type {}", eventType);
        }
    }

    private Optional<TenantSubscription> resolveTenantSubscription(JsonNode payment, JsonNode subscriptionNode) {
        String gatewaySubId = firstNonBlank(
                textOrNull(payment, "subscription"),
                textOrNull(subscriptionNode, "id")
        );
        if (gatewaySubId != null) {
            Optional<TenantSubscription> byGateway = subscriptionRepository
                    .findByGatewayProviderAndGatewaySubscriptionId(BillingProvider.ASAAS, gatewaySubId);
            if (byGateway.isPresent()) {
                return byGateway;
            }
        }

        String extRef = firstNonBlank(
                textOrNull(payment, "externalReference"),
                textOrNull(subscriptionNode, "externalReference")
        );
        UUID tenantFromRef = parseTenantIdFromExternalReference(extRef);
        if (tenantFromRef != null) {
            return subscriptionRepository.findByTenantId(tenantFromRef);
        }
        return Optional.empty();
    }

    private PlanCode resolveActivatedPlan(TenantSubscription sub, JsonNode payment, JsonNode subscriptionNode) {
        String extRef = firstNonBlank(
                textOrNull(payment, "externalReference"),
                textOrNull(subscriptionNode, "externalReference")
        );
        PlanCode fromRef = parsePlanFromExternalReference(extRef);
        if (fromRef != null) {
            return fromRef;
        }
        if (sub.getPendingPlanCode() == PlanCode.SOLO || sub.getPendingPlanCode() == PlanCode.TEAM) {
            return sub.getPendingPlanCode();
        }
        if (sub.getPlanCode() == PlanCode.SOLO || sub.getPlanCode() == PlanCode.TEAM) {
            return sub.getPlanCode();
        }
        if (payment != null && payment.hasNonNull("value")) {
            BigDecimal amount = BigDecimal.valueOf(payment.path("value").asDouble());
            if (amount.compareTo(BigDecimal.valueOf(PlanCode.TEAM.monthlyPriceCents(), 2)) >= 0) {
                return PlanCode.TEAM;
            }
        }
        return PlanCode.SOLO;
    }

    private Instant resolvePeriodEnd(JsonNode payment, Instant now) {
        Instant minPeriodEnd = now.plus(Duration.ofDays(31));
        String dueDateStr = textOrNull(payment, "dueDate");
        if (dueDateStr != null) {
            try {
                LocalDate due = LocalDate.parse(dueDateStr.length() >= 10 ? dueDateStr.substring(0, 10) : dueDateStr);
                Instant duePlusMonth = due.plusMonths(1).plusDays(1).atStartOfDay(BRAZIL_ZONE).toInstant();
                return duePlusMonth.isAfter(minPeriodEnd) ? duePlusMonth : minPeriodEnd;
            } catch (Exception ignored) {
                // Fall back to minPeriodEnd
            }
        }
        return minPeriodEnd;
    }

    private static String resolveEventId(JsonNode root, String eventType, JsonNode payment, JsonNode subscriptionNode) {
        String id = textOrNull(root, "id");
        if (id != null) {
            return id;
        }
        String resourceId = firstNonBlank(
                textOrNull(payment, "id"),
                textOrNull(subscriptionNode, "id"),
                textOrNull(root, "dateCreated"),
                UUID.randomUUID().toString()
        );
        return eventType + ":" + resourceId;
    }

    private static UUID parseTenantIdFromExternalReference(String ref) {
        if (ref == null || !ref.startsWith("benchos:")) {
            return null;
        }
        String[] parts = ref.split(":");
        if (parts.length < 2) {
            return null;
        }
        try {
            return UUID.fromString(parts[1]);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static PlanCode parsePlanFromExternalReference(String ref) {
        if (ref == null || !ref.startsWith("benchos:")) {
            return null;
        }
        String[] parts = ref.split(":");
        if (parts.length < 3) {
            return null;
        }
        try {
            PlanCode parsed = PlanCode.valueOf(parts[2]);
            return (parsed == PlanCode.SOLO || parsed == PlanCode.TEAM) ? parsed : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String value = node.path(field).asString();
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    public record WebhookProcessOutcome(String status, String message) {
    }
}
