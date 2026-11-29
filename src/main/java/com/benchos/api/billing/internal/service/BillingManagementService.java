package com.benchos.api.billing.internal.service;

import com.benchos.api.billing.BillingMethod;
import com.benchos.api.billing.PlanCode;
import com.benchos.api.billing.SubscriptionSnapshot;
import com.benchos.api.billing.SubscriptionStatus;
import com.benchos.api.billing.internal.config.BillingProperties;
import com.benchos.api.billing.internal.entity.TenantSubscription;
import com.benchos.api.billing.internal.gateway.BillingGateway;
import com.benchos.api.billing.internal.repository.TenantSubscriptionRepository;
import com.benchos.api.billing.internal.web.dto.CheckoutResponse;
import com.benchos.api.billing.internal.web.dto.InvoiceResponse;
import com.benchos.api.billing.internal.web.dto.SubscriptionResponse;
import com.benchos.api.shared.exception.BusinessRuleException;
import com.benchos.api.shared.exception.ResourceNotFoundException;
import com.benchos.api.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
public class BillingManagementService {

    private static final ZoneId BRAZIL_ZONE = ZoneId.of("America/Sao_Paulo");

    private final TenantSubscriptionRepository subscriptionRepository;
    private final SubscriptionService subscriptionService;
    private final BillingGateway billingGateway;
    private final BillingProperties billingProperties;

    public BillingManagementService(
            TenantSubscriptionRepository subscriptionRepository,
            SubscriptionService subscriptionService,
            BillingGateway billingGateway,
            BillingProperties billingProperties
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionService = subscriptionService;
        this.billingGateway = billingGateway;
        this.billingProperties = billingProperties;
    }

    @Transactional
    public CheckoutResponse startCheckout(PlanCode planCode, BillingMethod billingMethod) {
        validateSelfServicePlan(planCode);
        UUID tenantId = TenantContext.requireCurrentTenant();
        Instant now = Instant.now();

        TenantSubscription sub = findOrProvision(tenantId, now);
        if (sub.isBillingExempt()) {
            throw new BusinessRuleException("Esta oficina possui isenção de cobrança ativa.");
        }

        validateActiveUsersFitPlan(tenantId, planCode);

        BillingMethod effectiveMethod = billingMethod != null ? billingMethod : BillingMethod.UNDEFINED;
        TenantSubscriptionRepository.TenantBillingProfileProjection profile = subscriptionRepository
                .findBillingProfileByTenantId(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Dados da oficina não encontrados para faturamento."));

        String customerId = billingGateway.ensureCustomer(
                new BillingGateway.CustomerBillingProfile(
                        tenantId,
                        profile.getShopName(),
                        profile.getDocument(),
                        profile.getPhone(),
                        profile.getOwnerEmail(),
                        profile.getOwnerName()
                ),
                sub.getGatewayCustomerId()
        );

        boolean canReuseGatewaySub = sub.getGatewaySubscriptionId() != null
                && !sub.getGatewaySubscriptionId().isBlank()
                && sub.getStatus() != SubscriptionStatus.CANCELED
                && sub.getStatus() != SubscriptionStatus.EXPIRED;

        BillingGateway.GatewaySubscriptionResult result;
        if (canReuseGatewaySub) {
            result = billingGateway.updateSubscriptionPlan(
                    sub.getGatewaySubscriptionId(),
                    planCode,
                    effectiveMethod,
                    tenantId
            );
        } else {
            LocalDate nextDueDate = LocalDate.now(BRAZIL_ZONE);
            result = billingGateway.createMonthlySubscription(
                    customerId,
                    planCode,
                    effectiveMethod,
                    nextDueDate,
                    tenantId
            );
        }

        sub.attachGatewayCheckout(
                billingGateway.provider(),
                customerId,
                result.subscriptionId(),
                planCode,
                result.latestInvoiceUrl(),
                now
        );
        subscriptionRepository.save(sub);

        SubscriptionSnapshot snapshot = subscriptionService.getSubscriptionSnapshot(tenantId);
        return new CheckoutResponse(SubscriptionResponse.from(snapshot), sub.getLatestInvoiceUrl());
    }

    @Transactional
    public SubscriptionResponse changePlan(PlanCode targetPlan, BillingMethod billingMethod) {
        validateSelfServicePlan(targetPlan);
        UUID tenantId = TenantContext.requireCurrentTenant();
        Instant now = Instant.now();

        TenantSubscription sub = findOrProvision(tenantId, now);
        if (sub.isBillingExempt()) {
            throw new BusinessRuleException("Esta oficina possui isenção de cobrança ativa.");
        }
        if (sub.getGatewaySubscriptionId() == null || sub.getGatewaySubscriptionId().isBlank()
                || sub.effectiveStatus(now) == SubscriptionStatus.EXPIRED
                || sub.getStatus() == SubscriptionStatus.CANCELED) {
            throw new BusinessRuleException("Nenhuma assinatura ativa encontrada. Inicie uma nova assinatura pelo checkout.");
        }

        validateActiveUsersFitPlan(tenantId, targetPlan);

        BillingGateway.GatewaySubscriptionResult result = billingGateway.updateSubscriptionPlan(
                sub.getGatewaySubscriptionId(),
                targetPlan,
                billingMethod,
                tenantId
        );

        if (sub.getStatus() == SubscriptionStatus.ACTIVE) {
            sub.changeActivePlan(targetPlan, result.latestInvoiceUrl(), now);
        } else {
            sub.attachGatewayCheckout(
                    billingGateway.provider(),
                    sub.getGatewayCustomerId(),
                    result.subscriptionId(),
                    targetPlan,
                    result.latestInvoiceUrl(),
                    now
            );
        }
        subscriptionRepository.save(sub);

        return SubscriptionResponse.from(subscriptionService.getSubscriptionSnapshot(tenantId));
    }

    @Transactional
    public SubscriptionResponse cancelSubscription() {
        UUID tenantId = TenantContext.requireCurrentTenant();
        Instant now = Instant.now();

        TenantSubscription sub = findOrProvision(tenantId, now);
        if (sub.isBillingExempt()) {
            throw new BusinessRuleException("Esta oficina possui isenção de cobrança ativa.");
        }

        if (sub.getGatewaySubscriptionId() != null && !sub.getGatewaySubscriptionId().isBlank()) {
            billingGateway.cancelSubscription(sub.getGatewaySubscriptionId());
        }

        sub.markCanceled(now);
        subscriptionRepository.save(sub);
        return SubscriptionResponse.from(subscriptionService.getSubscriptionSnapshot(tenantId));
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> listInvoices() {
        UUID tenantId = TenantContext.requireCurrentTenant();
        TenantSubscription sub = subscriptionRepository.findByTenantId(tenantId).orElse(null);
        if (sub == null || sub.getGatewaySubscriptionId() == null || sub.getGatewaySubscriptionId().isBlank()) {
            return List.of();
        }
        return billingGateway.listSubscriptionInvoices(sub.getGatewaySubscriptionId()).stream()
                .map(InvoiceResponse::from)
                .toList();
    }

    private void validateSelfServicePlan(PlanCode planCode) {
        if (planCode != PlanCode.SOLO && planCode != PlanCode.TEAM) {
            throw new BusinessRuleException("Plano inválido para contratação direta. Escolha SOLO ou TEAM.");
        }
    }

    private void validateActiveUsersFitPlan(UUID tenantId, PlanCode targetPlan) {
        long activeUsers = subscriptionRepository.countActiveUsersByTenantId(tenantId);
        if (activeUsers > targetPlan.defaultMaxActiveUsers()) {
            throw new BusinessRuleException(
                    "Sua oficina possui " + activeUsers + " usuários ativos. O plano " + targetPlan.name()
                            + " permite até " + targetPlan.defaultMaxActiveUsers()
                            + " usuário(s). Desative os operadores excedentes antes de alterar para este plano."
            );
        }
    }

    private TenantSubscription findOrProvision(UUID tenantId, Instant now) {
        return subscriptionRepository.findByTenantId(tenantId)
                .orElseGet(() -> subscriptionRepository.save(
                        TenantSubscription.newTrial(tenantId, now, billingProperties.getTrialDays())
                ));
    }
}
