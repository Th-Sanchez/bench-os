package com.benchos.api.billing.internal.gateway;

import com.benchos.api.billing.BillingMethod;
import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.PlanCode;
import com.benchos.api.billing.internal.config.BillingProperties;
import com.benchos.api.shared.exception.BusinessRuleException;
import com.benchos.api.shared.validation.BrazilianIdentifiers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Asaas API v3 implementation for Brazilian recurring SaaS billing (Pix, Credit Card, Boleto and hosted invoice URL).
 */
@Component
public class AsaasBillingGateway implements BillingGateway {

    private static final Logger log = LoggerFactory.getLogger(AsaasBillingGateway.class);
    private static final String USER_AGENT = "BenchOS-API/1.0";

    private final BillingProperties billingProperties;
    private final ObjectMapper objectMapper;

    public AsaasBillingGateway(BillingProperties billingProperties, ObjectMapper objectMapper) {
        this.billingProperties = billingProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public BillingProvider provider() {
        return BillingProvider.ASAAS;
    }

    @Override
    public boolean isConfigured() {
        return billingProperties.getAsaas().isConfigured();
    }

    @Override
    public String ensureCustomer(CustomerBillingProfile profile, String existingCustomerId) {
        if (existingCustomerId != null && !existingCustomerId.isBlank()) {
            return existingCustomerId;
        }
        requireConfigured();

        String normalizedDoc = BrazilianIdentifiers.normalizeDocument(profile.document());
        String digitsPhone = digitsOnly(profile.phone());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", profile.shopName());
        if (!normalizedDoc.isEmpty()) {
            body.put("cpfCnpj", normalizedDoc);
        }
        if (profile.ownerEmail() != null && !profile.ownerEmail().isBlank()) {
            body.put("email", profile.ownerEmail());
        }
        if (digitsPhone.length() >= 10) {
            body.put("mobilePhone", digitsPhone);
        }
        body.put("externalReference", profile.tenantId().toString());
        body.put("notificationDisabled", false);

        JsonNode created = postJson("/customers", body);
        String customerId = textOrNull(created, "id");
        if (customerId == null) {
            throw new BusinessRuleException("Não foi possível cadastrar a oficina no gateway de pagamento.");
        }
        return customerId;
    }

    @Override
    public GatewaySubscriptionResult createMonthlySubscription(
            String customerId,
            PlanCode planCode,
            BillingMethod billingMethod,
            LocalDate nextDueDate,
            UUID tenantId
    ) {
        requireConfigured();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", customerId);
        body.put("billingType", (billingMethod != null ? billingMethod : BillingMethod.UNDEFINED).name());
        body.put("value", planValueBrl(planCode));
        body.put("nextDueDate", nextDueDate.toString());
        body.put("cycle", "MONTHLY");
        body.put("description", planDescription(planCode));
        body.put("externalReference", buildExternalReference(tenantId, planCode));

        JsonNode created = postJson("/subscriptions", body);
        String subscriptionId = textOrNull(created, "id");
        if (subscriptionId == null) {
            throw new BusinessRuleException("Não foi possível criar a assinatura recorrente no Asaas.");
        }

        String status = textOrNull(created, "status");
        LocalDate due = parseDateOrNull(textOrNull(created, "nextDueDate"));
        String invoiceUrl = findLatestInvoiceUrl(subscriptionId);
        return new GatewaySubscriptionResult(subscriptionId, status, invoiceUrl, due);
    }

    @Override
    public GatewaySubscriptionResult updateSubscriptionPlan(
            String subscriptionId,
            PlanCode newPlanCode,
            BillingMethod billingMethod,
            UUID tenantId
    ) {
        requireConfigured();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("value", planValueBrl(newPlanCode));
        if (billingMethod != null) {
            body.put("billingType", billingMethod.name());
        }
        body.put("description", planDescription(newPlanCode));
        body.put("externalReference", buildExternalReference(tenantId, newPlanCode));
        body.put("updatePendingPayments", true);

        JsonNode updated = putJson("/subscriptions/" + subscriptionId, body);
        String status = textOrNull(updated, "status");
        LocalDate due = parseDateOrNull(textOrNull(updated, "nextDueDate"));
        String invoiceUrl = findLatestInvoiceUrl(subscriptionId);
        return new GatewaySubscriptionResult(subscriptionId, status, invoiceUrl, due);
    }

    @Override
    public void cancelSubscription(String subscriptionId) {
        if (subscriptionId == null || subscriptionId.isBlank()) {
            return;
        }
        requireConfigured();
        try {
            restClient()
                    .delete()
                    .uri("/subscriptions/{id}", subscriptionId)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            // 404 means already deleted on Asaas side — treat as idempotent success
            if (ex.getStatusCode().value() == 404) {
                log.info("Asaas subscription {} already removed (404)", subscriptionId);
                return;
            }
            throw translateAsaasError("cancelar assinatura", ex);
        } catch (Exception ex) {
            log.error("Failed communicating with Asaas while canceling subscription {}", subscriptionId, ex);
            throw new BusinessRuleException("Falha ao comunicar com o gateway de pagamento. Tente novamente.");
        }
    }

    @Override
    public List<GatewayInvoice> listSubscriptionInvoices(String subscriptionId) {
        if (subscriptionId == null || subscriptionId.isBlank() || !isConfigured()) {
            return List.of();
        }
        JsonNode response = getJson("/subscriptions/" + subscriptionId + "/payments?limit=12");
        JsonNode data = response.path("data");
        if (!data.isArray()) {
            return List.of();
        }
        List<GatewayInvoice> invoices = new ArrayList<>();
        for (JsonNode item : data) {
            String id = textOrNull(item, "id");
            if (id == null) {
                continue;
            }
            BigDecimal value = item.hasNonNull("value")
                    ? BigDecimal.valueOf(item.path("value").asDouble()).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            invoices.add(new GatewayInvoice(
                    id,
                    textOrNull(item, "status"),
                    value,
                    textOrNull(item, "billingType"),
                    parseDateOrNull(textOrNull(item, "dueDate")),
                    parseDateOrNull(textOrNull(item, "paymentDate")),
                    textOrNull(item, "invoiceUrl"),
                    textOrNull(item, "description")
            ));
        }
        return invoices;
    }

    public static String buildExternalReference(UUID tenantId, PlanCode planCode) {
        return "benchos:" + tenantId + ":" + planCode.name();
    }

    private String findLatestInvoiceUrl(String subscriptionId) {
        try {
            List<GatewayInvoice> invoices = listSubscriptionInvoices(subscriptionId);
            return invoices.stream()
                    .filter(inv -> inv.invoiceUrl() != null && !inv.invoiceUrl().isBlank())
                    .map(GatewayInvoice::invoiceUrl)
                    .findFirst()
                    .orElse(null);
        } catch (Exception ex) {
            log.warn("Could not immediately fetch first invoiceUrl for Asaas subscription {}: {}",
                    subscriptionId, ex.getMessage());
            return null;
        }
    }

    private JsonNode getJson(String path) {
        try {
            String raw = restClient()
                    .get()
                    .uri(path)
                    .retrieve()
                    .body(String.class);
            return parseTree(raw);
        } catch (RestClientResponseException ex) {
            throw translateAsaasError("consultar dados", ex);
        } catch (Exception ex) {
            log.error("Failed GET {} on Asaas", path, ex);
            throw new BusinessRuleException("Falha ao comunicar com o gateway de pagamento. Tente novamente.");
        }
    }

    private JsonNode postJson(String path, Map<String, Object> body) {
        try {
            String raw = restClient()
                    .post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            return parseTree(raw);
        } catch (RestClientResponseException ex) {
            throw translateAsaasError("processar cobrança", ex);
        } catch (Exception ex) {
            log.error("Failed POST {} on Asaas", path, ex);
            throw new BusinessRuleException("Falha ao comunicar com o gateway de pagamento. Tente novamente.");
        }
    }

    private JsonNode putJson(String path, Map<String, Object> body) {
        try {
            String raw = restClient()
                    .put()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            return parseTree(raw);
        } catch (RestClientResponseException ex) {
            throw translateAsaasError("atualizar assinatura", ex);
        } catch (Exception ex) {
            log.error("Failed PUT {} on Asaas", path, ex);
            throw new BusinessRuleException("Falha ao comunicar com o gateway de pagamento. Tente novamente.");
        }
    }

    private RestClient restClient() {
        BillingProperties.AsaasProperties cfg = billingProperties.getAsaas();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(cfg.getConnectTimeoutMs());
        factory.setReadTimeout(cfg.getReadTimeoutMs());
        String baseUrl = cfg.getBaseUrl().endsWith("/")
                ? cfg.getBaseUrl().substring(0, cfg.getBaseUrl().length() - 1)
                : cfg.getBaseUrl();
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("access_token", cfg.getApiKey())
                .defaultHeader("User-Agent", USER_AGENT)
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new BusinessRuleException(
                    "Integração de cobrança ainda não configurada neste ambiente (ASAAS_API_KEY ausente)."
            );
        }
    }

    private BusinessRuleException translateAsaasError(String action, RestClientResponseException ex) {
        String extracted = null;
        try {
            JsonNode tree = parseTree(ex.getResponseBodyAsString());
            JsonNode errors = tree.path("errors");
            if (errors.isArray() && !errors.isEmpty()) {
                extracted = textOrNull(errors.get(0), "description");
            }
        } catch (Exception ignored) {
            // Fall back to generic message
        }
        log.warn("Asaas error during {} (HTTP {}): {}", action, ex.getStatusCode().value(),
                extracted != null ? extracted : ex.getMessage());
        if (extracted != null && !extracted.isBlank()) {
            return new BusinessRuleException("Gateway de pagamento: " + extracted);
        }
        return new BusinessRuleException("Não foi possível " + action + " no gateway de pagamento.");
    }

    private JsonNode parseTree(String raw) {
        if (raw == null || raw.isBlank()) {
            return objectMapper.createObjectNode();
        }
        return objectMapper.readTree(raw);
    }

    private static BigDecimal planValueBrl(PlanCode planCode) {
        return BigDecimal.valueOf(planCode.monthlyPriceCents(), 2);
    }

    private static String planDescription(PlanCode planCode) {
        return switch (planCode) {
            case SOLO -> "BenchOS Plano Solo — Assinatura Mensal";
            case TEAM -> "BenchOS Plano Equipe — Assinatura Mensal";
            default -> "BenchOS — Assinatura Mensal";
        };
    }

    private static String digitsOnly(String raw) {
        return raw == null ? "" : raw.replaceAll("\\D", "");
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String value = node.path(field).asString();
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static LocalDate parseDateOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.length() >= 10 ? value.substring(0, 10) : value);
        } catch (Exception ignored) {
            return null;
        }
    }
}
