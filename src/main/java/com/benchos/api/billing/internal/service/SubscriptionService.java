package com.benchos.api.billing.internal.service;

import com.benchos.api.billing.PlanFeature;
import com.benchos.api.billing.SubscriptionAccessQuery;
import com.benchos.api.billing.SubscriptionSnapshot;
import com.benchos.api.billing.SubscriptionStatus;
import com.benchos.api.billing.internal.config.BillingProperties;
import com.benchos.api.billing.internal.entity.TenantSubscription;
import com.benchos.api.billing.internal.repository.TenantSubscriptionRepository;
import com.benchos.api.shared.exception.PaymentRequiredException;
import com.benchos.api.shared.security.SubscriptionWriteGuard;
import com.benchos.api.shared.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class SubscriptionService implements SubscriptionAccessQuery, SubscriptionWriteGuard {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    public static final String CODE_SUBSCRIPTION_READ_ONLY = "SUBSCRIPTION_READ_ONLY";
    public static final String CODE_PLAN_USER_LIMIT_REACHED = "PLAN_USER_LIMIT_REACHED";
    public static final String CODE_PLAN_FEATURE_REQUIRED = "PLAN_FEATURE_REQUIRED";

    private final TenantSubscriptionRepository subscriptionRepository;
    private final BillingProperties billingProperties;
    private final BillingEmailService billingEmailService;

    public SubscriptionService(
            TenantSubscriptionRepository subscriptionRepository,
            BillingProperties billingProperties,
            BillingEmailService billingEmailService
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.billingProperties = billingProperties;
        this.billingEmailService = billingEmailService;
    }

    @Override
    @Transactional
    public void provisionTrialForTenant(UUID tenantId) {
        if (subscriptionRepository.findByTenantId(tenantId).isPresent()) {
            return;
        }
        TenantSubscription trial = TenantSubscription.newTrial(
                tenantId,
                Instant.now(),
                billingProperties.getTrialDays()
        );
        subscriptionRepository.save(trial);
    }

    @Transactional
    public SubscriptionSnapshot getCurrentTenantSubscription() {
        UUID tenantId = TenantContext.requireCurrentTenant();
        return getSubscriptionSnapshot(tenantId);
    }

    @Override
    @Transactional
    public SubscriptionSnapshot getSubscriptionSnapshot(UUID tenantId) {
        Instant now = Instant.now();
        TenantSubscription sub = findOrProvision(tenantId, now);
        long activeUsers = subscriptionRepository.countActiveUsersByTenantId(tenantId);
        SubscriptionStatus effective = sub.effectiveStatus(now);
        return new SubscriptionSnapshot(
                sub.getTenantId(),
                sub.getPlanCode(),
                sub.getPendingPlanCode(),
                effective,
                sub.isBillingExempt(),
                sub.isReadOnly(now),
                billingProperties.getAsaas().isConfigured(),
                sub.getMaxActiveUsers(),
                activeUsers,
                sub.getTrialEndsAt(),
                sub.daysRemainingInTrial(now),
                sub.getCurrentPeriodStart(),
                sub.getCurrentPeriodEnd(),
                sub.getGracePeriodEndsAt(),
                sub.getCanceledAt(),
                sub.getGatewayProvider(),
                sub.getLatestInvoiceUrl(),
                sub.effectiveFeatures(now)
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WriteBlock> checkWriteAccess(UUID tenantId) {
        if (!billingProperties.isEnforcementEnabled()) {
            return Optional.empty();
        }
        Optional<TenantSubscription> maybeSub = subscriptionRepository.findByTenantId(tenantId);
        if (maybeSub.isEmpty()) {
            return Optional.empty();
        }
        TenantSubscription sub = maybeSub.get();
        Instant now = Instant.now();
        if (sub.isReadOnly(now)) {
            return Optional.of(new WriteBlock(
                    CODE_SUBSCRIPTION_READ_ONLY,
                    "Seu período de teste ou assinatura expirou. Seus dados continuam seguros em modo somente leitura; regularize o plano no Painel Web para continuar registrando alterações."
            ));
        }
        return Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasFeature(UUID tenantId, PlanFeature feature) {
        if (!billingProperties.isEnforcementEnabled()) {
            return true;
        }
        Optional<TenantSubscription> maybeSub = subscriptionRepository.findByTenantId(tenantId);
        if (maybeSub.isEmpty()) {
            return true;
        }
        return maybeSub.get().hasFeature(feature, Instant.now());
    }

    @Override
    @Transactional(readOnly = true)
    public void assertFeatureEnabled(UUID tenantId, PlanFeature feature) {
        if (!billingProperties.isEnforcementEnabled()) {
            return;
        }
        Optional<TenantSubscription> maybeSub = subscriptionRepository.findByTenantId(tenantId);
        if (maybeSub.isEmpty()) {
            return;
        }
        TenantSubscription sub = maybeSub.get();
        Instant now = Instant.now();
        if (sub.isReadOnly(now)) {
            throw new PaymentRequiredException(
                    CODE_SUBSCRIPTION_READ_ONLY,
                    "Sua assinatura está inativa (modo somente leitura). Regularize o plano no Painel Web para continuar."
            );
        }
        if (!sub.hasFeature(feature, now)) {
            throw new PaymentRequiredException(
                    CODE_PLAN_FEATURE_REQUIRED,
                    "O recurso \"" + feature.ptBrLabel() + "\" está disponível a partir do plano Equipe."
            );
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void assertCanActivateAdditionalUser(UUID tenantId, long currentActiveUsers) {
        if (!billingProperties.isEnforcementEnabled()) {
            return;
        }
        Optional<TenantSubscription> maybeSub = subscriptionRepository.findByTenantId(tenantId);
        if (maybeSub.isEmpty()) {
            return;
        }
        TenantSubscription sub = maybeSub.get();
        if (sub.isBillingExempt()) {
            return;
        }
        if (currentActiveUsers >= sub.getMaxActiveUsers()) {
            throw new PaymentRequiredException(
                    CODE_PLAN_USER_LIMIT_REACHED,
                    "Seu plano atual (" + sub.getPlanCode().name() + ") permite até " + sub.getMaxActiveUsers()
                            + " usuário(s) ativo(s). Faça upgrade para o plano Equipe para adicionar operadores."
            );
        }
    }

    @Scheduled(
            cron = "${benchos.billing.expiration-cron:0 15 3 * * *}",
            zone = "${benchos.billing.expiration-zone:America/Sao_Paulo}"
    )
    @Transactional
    public int expireOverdueSubscriptions() {
        Instant now = Instant.now();
        List<TenantSubscription> due = subscriptionRepository.findDueForExpiration(now);
        if (due.isEmpty()) {
            return 0;
        }
        for (TenantSubscription sub : due) {
            sub.markExpired(now);
        }
        subscriptionRepository.saveAll(due);
        log.info("Marked {} overdue/expired tenant subscription(s) as EXPIRED", due.size());
        return due.size();
    }

    @Scheduled(
            cron = "${benchos.billing.trial-reminder-cron:0 0 9 * * *}",
            zone = "${benchos.billing.expiration-zone:America/Sao_Paulo}"
    )
    @Transactional
    public int sendTrialEndingReminders() {
        Instant now = Instant.now();
        Instant threshold = now.plus(Duration.ofDays(billingProperties.getTrialReminderDaysBefore()));
        List<TenantSubscription> due = subscriptionRepository.findTrialsDueForReminder(now, threshold);
        if (due.isEmpty()) {
            return 0;
        }
        for (TenantSubscription sub : due) {
            Integer daysRemaining = sub.daysRemainingInTrial(now);
            billingEmailService.sendTrialEndingSoonEmail(
                    sub.getTenantId(),
                    daysRemaining != null ? daysRemaining : billingProperties.getTrialReminderDaysBefore()
            );
            sub.markTrialReminderSent(now);
        }
        subscriptionRepository.saveAll(due);
        log.info("Sent {} trial-ending reminder email(s)", due.size());
        return due.size();
    }

    private TenantSubscription findOrProvision(UUID tenantId, Instant now) {
        return subscriptionRepository.findByTenantId(tenantId)
                .orElseGet(() -> subscriptionRepository.save(
                        TenantSubscription.newTrial(tenantId, now, billingProperties.getTrialDays())
                ));
    }
}
