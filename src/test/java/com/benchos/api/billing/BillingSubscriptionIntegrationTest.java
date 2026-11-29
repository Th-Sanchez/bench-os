package com.benchos.api.billing;

import com.benchos.api.BenchOsApplication;
import com.benchos.api.TestcontainersConfiguration;
import com.benchos.api.billing.internal.entity.TenantSubscription;
import com.benchos.api.billing.internal.repository.TenantSubscriptionRepository;
import com.benchos.api.billing.internal.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class BillingSubscriptionIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TenantSubscriptionRepository subscriptionRepository;

    @Autowired
    private SubscriptionService subscriptionService;

    private MockMvc mockMvc;

    private record RegisteredShop(UUID tenantId, String accessToken) {
    }

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
        jdbcTemplate.execute("DELETE FROM billing_webhook_events");
        jdbcTemplate.execute("DELETE FROM tenant_subscriptions");
        jdbcTemplate.execute("DELETE FROM customers");
        jdbcTemplate.execute("DELETE FROM users");
        jdbcTemplate.execute("DELETE FROM tenant_settings");
        jdbcTemplate.execute("DELETE FROM tenants");
    }

    @Test
    void modulithStructureRemainsValidWithBillingModule() {
        ApplicationModules.of(BenchOsApplication.class).verify();
    }

    @Test
    void registerProvisions14DayTrialWithFullAccess() throws Exception {
        RegisteredShop shop = registerShop("Oficina Trial", "owner@trial.com");

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("TRIAL"))
                .andExpect(jsonPath("$.status").value("TRIALING"))
                .andExpect(jsonPath("$.billingExempt").value(false))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.maxActiveUsers").value(5))
                .andExpect(jsonPath("$.activeUsersCount").value(1))
                .andExpect(jsonPath("$.daysRemainingInTrial").value(14))
                .andExpect(jsonPath("$.features.length()").value(3));

        // During trial, writes and TEAM features work smoothly
        mockMvc.perform(get("/api/v1/orders/analytics")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk());
    }

    @Test
    void expiredTrialEnforcesSoftReadOnlyWithoutBlockingReads() throws Exception {
        RegisteredShop shop = registerShop("Oficina Expirada", "owner@expired.com");

        // Force trial_ends_at into the past
        jdbcTemplate.update(
                "UPDATE tenant_subscriptions SET trial_ends_at = ? WHERE tenant_id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(2))),
                shop.tenantId()
        );

        // Subscription endpoint reports EXPIRED + readOnly=true
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED"))
                .andExpect(jsonPath("$.readOnly").value(true));

        // Reads stay accessible so workshop never loses historical data
        mockMvc.perform(get("/api/v1/customers")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk());

        // Operational writes are blocked with 402 Payment Required
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Maria Teste",
                                "phone", "11999990001"
                        ))))
                .andExpect(status().is(402))
                .andExpect(jsonPath("$.code").value(SubscriptionService.CODE_SUBSCRIPTION_READ_ONLY));

        // Scheduled expiration job persists status=EXPIRED in DB
        int expiredCount = subscriptionService.expireOverdueSubscriptions();
        assertThat(expiredCount).isEqualTo(1);
        TenantSubscription persisted = subscriptionRepository.findByTenantId(shop.tenantId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
    }

    @Test
    void soloPlanAllowsCoreWritesButEnforcesSingleUserAndTeamFeatureGates() throws Exception {
        RegisteredShop shop = registerShop("Oficina Solo", "owner@solo.com");

        TenantSubscription sub = subscriptionRepository.findByTenantId(shop.tenantId()).orElseThrow();
        Instant now = Instant.now();
        sub.activatePlan(
                PlanCode.SOLO,
                now,
                now.plus(Duration.ofDays(30)),
                BillingProvider.ASAAS,
                "cus_solo_1",
                "sub_solo_1",
                "https://sandbox.asaas.com/i/solo1",
                now
        );
        subscriptionRepository.save(sub);

        // Core write works on SOLO
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Joao Cliente",
                                "phone", "11988887777"
                        ))))
                .andExpect(status().isCreated());

        // Adding a 2nd user is blocked (SOLO maxActiveUsers = 1)
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Tecnico Extra",
                                "email", "tech@solo.com",
                                "password", "SenhaForte123",
                                "role", "TECHNICIAN"
                        ))))
                .andExpect(status().is(402))
                .andExpect(jsonPath("$.code").value(SubscriptionService.CODE_PLAN_USER_LIMIT_REACHED));

        // TEAM features (Analytics, Commissions, Branding) return 402 PLAN_FEATURE_REQUIRED
        mockMvc.perform(get("/api/v1/orders/analytics")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().is(402))
                .andExpect(jsonPath("$.code").value(SubscriptionService.CODE_PLAN_FEATURE_REQUIRED));

        mockMvc.perform(get("/api/v1/orders/commissions")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().is(402))
                .andExpect(jsonPath("$.code").value(SubscriptionService.CODE_PLAN_FEATURE_REQUIRED));

        mockMvc.perform(put("/api/v1/tenant/settings/branding")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "shopAddress", "Rua Teste, 100"
                        ))))
                .andExpect(status().is(402))
                .andExpect(jsonPath("$.code").value(SubscriptionService.CODE_PLAN_FEATURE_REQUIRED));

        // Upgrading to TEAM unlocks operators and TEAM features immediately
        sub.activatePlan(
                PlanCode.TEAM,
                now,
                now.plus(Duration.ofDays(30)),
                BillingProvider.ASAAS,
                "cus_solo_1",
                "sub_team_1",
                "https://sandbox.asaas.com/i/team1",
                now
        );
        subscriptionRepository.save(sub);

        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Tecnico Equipe",
                                "email", "tech@solo.com",
                                "password", "SenhaForte123",
                                "role", "TECHNICIAN"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/orders/analytics")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/tenant/settings/branding")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "shopAddress", "Rua Teste, 100"
                        ))))
                .andExpect(status().isOk());
    }

    @Test
    void billingExemptTenantNeverExpiresAndHasFullAccess() throws Exception {
        RegisteredShop shop = registerShop("Oficina Fundador", "founder@benchos.app.br");

        jdbcTemplate.update(
                "UPDATE tenant_subscriptions SET status = 'EXPIRED', trial_ends_at = ?, billing_exempt = TRUE WHERE tenant_id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(30))),
                shop.tenantId()
        );

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.billingExempt").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.readOnly").value(false));

        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + shop.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Cliente Fundador",
                                "phone", "11977776666"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/orders/analytics")
                        .header("Authorization", "Bearer " + shop.accessToken()))
                .andExpect(status().isOk());
    }

    @Test
    void trialReminderJobSendsOnceWhenWithinThreshold() throws Exception {
        RegisteredShop shop = registerShop("Oficina Lembrete", "owner@reminder.com");

        jdbcTemplate.update(
                "UPDATE tenant_subscriptions SET trial_ends_at = ? WHERE tenant_id = ?",
                Timestamp.from(Instant.now().plus(Duration.ofDays(2))),
                shop.tenantId()
        );

        int firstRun = subscriptionService.sendTrialEndingReminders();
        assertThat(firstRun).isEqualTo(1);

        // Second run must be idempotent (already marked trial_reminder_sent_at)
        int secondRun = subscriptionService.sendTrialEndingReminders();
        assertThat(secondRun).isEqualTo(0);

        TenantSubscription persisted = subscriptionRepository.findByTenantId(shop.tenantId()).orElseThrow();
        assertThat(persisted.getTrialReminderSentAt()).isNotNull();
    }

    private RegisteredShop registerShop(String shopName, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "shopName", shopName,
                                "document", "11444777000161",
                                "phone", "11999998888",
                                "ownerName", "Dono Teste",
                                "email", email,
                                "password", "SenhaForte123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new RegisteredShop(
                UUID.fromString(json.path("tenant").path("id").asText()),
                json.path("accessToken").asText()
        );
    }
}
