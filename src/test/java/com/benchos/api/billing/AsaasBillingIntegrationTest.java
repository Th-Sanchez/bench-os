package com.benchos.api.billing;

import com.benchos.api.TestcontainersConfiguration;
import com.benchos.api.billing.internal.config.BillingProperties;
import com.benchos.api.billing.internal.web.BillingWebhookController;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AsaasBillingIntegrationTest {

    private static final String TEST_API_KEY = "$aact_test_benchos_key";
    private static final String TEST_WEBHOOK_TOKEN = "whsec_benchos_asaas_token_123";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BillingProperties billingProperties;

    private MockMvc mockMvc;
    private HttpServer mockAsaas;
    private String originalBaseUrl;
    private String originalApiKey;
    private String originalWebhookToken;

    private final List<String> recordedCalls = new CopyOnWriteArrayList<>();
    private final AtomicReference<Double> lastSubscriptionValue = new AtomicReference<>(0.0);

    private record RegisteredShop(UUID tenantId, String accessToken) {
    }

    @BeforeEach
    void setUp() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();

        jdbcTemplate.execute("DELETE FROM billing_webhook_events");
        jdbcTemplate.execute("DELETE FROM tenant_subscriptions");
        jdbcTemplate.execute("DELETE FROM customers");
        jdbcTemplate.execute("DELETE FROM users");
        jdbcTemplate.execute("DELETE FROM tenant_settings");
        jdbcTemplate.execute("DELETE FROM tenants");

        recordedCalls.clear();
        lastSubscriptionValue.set(0.0);

        mockAsaas = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = mockAsaas.getAddress().getPort();

        mockAsaas.createContext("/v3/customers", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("access_token")).isEqualTo(TEST_API_KEY);
            recordedCalls.add(exchange.getRequestMethod() + " /v3/customers");
            sendJson(exchange, 200, "{\"id\":\"cus_mock_001\",\"name\":\"Oficina Asaas\"}");
        });

        mockAsaas.createContext("/v3/subscriptions", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("access_token")).isEqualTo(TEST_API_KEY);
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            recordedCalls.add(method + " " + path);

            if ("POST".equals(method) && "/v3/subscriptions".equals(path)) {
                JsonNode json = objectMapper.readTree(body);
                lastSubscriptionValue.set(json.path("value").asDouble());
                sendJson(exchange, 200, """
                        {
                          "id": "sub_mock_001",
                          "customer": "cus_mock_001",
                          "status": "ACTIVE",
                          "value": %s,
                          "cycle": "MONTHLY",
                          "nextDueDate": "2026-12-27"
                        }
                        """.formatted(json.path("value").asDouble()));
            } else if ("GET".equals(method) && path.endsWith("/payments")) {
                sendJson(exchange, 200, """
                        {
                          "data": [
                            {
                              "id": "pay_mock_001",
                              "status": "PENDING",
                              "value": %s,
                              "billingType": "PIX",
                              "dueDate": "2026-12-27",
                              "invoiceUrl": "https://sandbox.asaas.com/i/pay_mock_001",
                              "description": "BenchOS Assinatura Mensal"
                            }
                          ]
                        }
                        """.formatted(lastSubscriptionValue.get() > 0 ? lastSubscriptionValue.get() : 99.0));
            } else if ("PUT".equals(method) && path.startsWith("/v3/subscriptions/")) {
                JsonNode json = objectMapper.readTree(body);
                lastSubscriptionValue.set(json.path("value").asDouble());
                sendJson(exchange, 200, """
                        {
                          "id": "sub_mock_001",
                          "status": "ACTIVE",
                          "value": %s,
                          "nextDueDate": "2026-12-27"
                        }
                        """.formatted(json.path("value").asDouble()));
            } else if ("DELETE".equals(method) && path.startsWith("/v3/subscriptions/")) {
                sendJson(exchange, 200, "{\"deleted\":true,\"id\":\"sub_mock_001\"}");
            } else {
                sendJson(exchange, 404, "{\"errors\":[{\"description\":\"Not found\"}]}");
            }
        });

        mockAsaas.start();

        originalBaseUrl = billingProperties.getAsaas().getBaseUrl();
        originalApiKey = billingProperties.getAsaas().getApiKey();
        originalWebhookToken = billingProperties.getAsaas().getWebhookToken();

        billingProperties.getAsaas().setBaseUrl("http://127.0.0.1:" + port + "/v3");
        billingProperties.getAsaas().setApiKey(TEST_API_KEY);
        billingProperties.getAsaas().setWebhookToken(TEST_WEBHOOK_TOKEN);
    }

    @AfterEach
    void tearDown() {
        billingProperties.getAsaas().setBaseUrl(originalBaseUrl);
        billingProperties.getAsaas().setApiKey(originalApiKey);
        billingProperties.getAsaas().setWebhookToken(originalWebhookToken);
        if (mockAsaas != null) {
            mockAsaas.stop(0);
        }
    }

    @Test
    void endToEndAsaasCheckoutWebhookIdempotencyPlanChangeOverdueAndCancel() throws Exception {
        RegisteredShop shop = registerShop("Oficina Asaas", "owner@asaas-test.com");

        // 1. Start checkout for TEAM plan via PIX
        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "planCode", "TEAM",
                                "billingMethod", "PIX"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkoutUrl").value("https://sandbox.asaas.com/i/pay_mock_001"))
                .andExpect(jsonPath("$.subscription.pendingPlanCode").value("TEAM"))
                .andExpect(jsonPath("$.subscription.gatewayProvider").value("ASAAS"))
                .andExpect(jsonPath("$.subscription.gatewayConfigured").value(true));

        assertThat(recordedCalls).contains("POST /v3/customers", "POST /v3/subscriptions");
        assertThat(lastSubscriptionValue.get()).isEqualTo(59.0);

        // 2. Webhook rejects missing or invalid token
        String paymentReceivedPayload = """
                {
                  "id": "evt_pay_001",
                  "event": "PAYMENT_RECEIVED",
                  "payment": {
                    "id": "pay_mock_001",
                    "customer": "cus_mock_001",
                    "subscription": "sub_mock_001",
                    "value": 59.00,
                    "dueDate": "2026-12-27",
                    "invoiceUrl": "https://sandbox.asaas.com/i/pay_mock_001"
                  }
                }
                """;

        mockMvc.perform(post("/api/v1/webhooks/billing/asaas")
                        .header(BillingWebhookController.ASAAS_TOKEN_HEADER, "wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentReceivedPayload))
                .andExpect(status().isUnauthorized());

        // 3. Valid webhook activates TEAM plan
        mockMvc.perform(post("/api/v1/webhooks/billing/asaas")
                        .header(BillingWebhookController.ASAAS_TOKEN_HEADER, TEST_WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentReceivedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.status").value("PROCESSED"));

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("TEAM"))
                .andExpect(jsonPath("$.pendingPlanCode").doesNotExist())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.maxActiveUsers").value(5))
                .andExpect(jsonPath("$.readOnly").value(false));

        // 4. Duplicate webhook event is safely ignored (idempotent)
        mockMvc.perform(post("/api/v1/webhooks/billing/asaas")
                        .header(BillingWebhookController.ASAAS_TOKEN_HEADER, TEST_WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentReceivedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DUPLICATE"));

        // 5. Invoices endpoint lists Asaas payments
        mockMvc.perform(get("/api/v1/billing/invoices")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("pay_mock_001"))
                .andExpect(jsonPath("$[0].invoiceUrl").value("https://sandbox.asaas.com/i/pay_mock_001"));

        // 6. Downgrade TEAM -> SOLO blocked while 2 active users exist, succeeds after deactivating 2nd user
        MvcResult createTechRes = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Tecnico 2",
                                "email", "tech2@asaas-test.com",
                                "password", "SenhaForte123",
                                "role", "TECHNICIAN"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String techId = objectMapper.readTree(createTechRes.getResponse().getContentAsString()).path("id").asString();

        mockMvc.perform(post("/api/v1/billing/change-plan")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("planCode", "SOLO"))))
                .andExpect(status().is(422));

        mockMvc.perform(patch("/api/v1/users/" + techId + "/status")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("active", false))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/billing/change-plan")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("planCode", "SOLO"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("SOLO"))
                .andExpect(jsonPath("$.maxActiveUsers").value(1));
        assertThat(lastSubscriptionValue.get()).isEqualTo(39.0);

        // 7. Overdue webhook transitions to PAST_DUE with grace period
        String overduePayload = """
                {
                  "id": "evt_overdue_001",
                  "event": "PAYMENT_OVERDUE",
                  "payment": {
                    "id": "pay_mock_002",
                    "subscription": "sub_mock_001",
                    "invoiceUrl": "https://sandbox.asaas.com/i/pay_mock_002"
                  }
                }
                """;
        mockMvc.perform(post("/api/v1/webhooks/billing/asaas")
                        .header(BillingWebhookController.ASAAS_TOKEN_HEADER, TEST_WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overduePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSED"));

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAST_DUE"))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.gracePeriodEndsAt").isNotEmpty());

        // 8. Cancel subscription calls DELETE on Asaas and marks CANCELED while keeping paid period access
        mockMvc.perform(post("/api/v1/billing/cancel")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.canceledAt").isNotEmpty());

        assertThat(recordedCalls).contains("DELETE /v3/subscriptions/sub_mock_001");
    }

    private RegisteredShop registerShop(String shopName, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "shopName", shopName,
                                "document", "11222333000181",
                                "phone", "11999998888",
                                "ownerName", "Dono Asaas",
                                "email", email,
                                "password", "SenhaForte123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new RegisteredShop(
                UUID.fromString(json.path("tenant").path("id").asString()),
                json.path("accessToken").asString()
        );
    }

    private static void sendJson(com.sun.net.httpserver.HttpExchange exchange, int statusCode, String json)
            throws java.io.IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
