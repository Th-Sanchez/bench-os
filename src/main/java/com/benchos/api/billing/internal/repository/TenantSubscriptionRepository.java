package com.benchos.api.billing.internal.repository;

import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.internal.entity.TenantSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, UUID> {

    Optional<TenantSubscription> findByTenantId(UUID tenantId);

    Optional<TenantSubscription> findByGatewayProviderAndGatewaySubscriptionId(
            BillingProvider gatewayProvider,
            String gatewaySubscriptionId
    );

    @Query(value = "SELECT COUNT(*) FROM users WHERE tenant_id = :tenantId AND active = TRUE", nativeQuery = true)
    long countActiveUsersByTenantId(@Param("tenantId") UUID tenantId);

    @Query(value = """
            SELECT t.name AS shopName,
                   t.document AS document,
                   t.phone AS phone,
                   u.email AS ownerEmail,
                   u.name AS ownerName
            FROM tenants t
            JOIN users u ON u.tenant_id = t.id AND u.role = 'OWNER'
            WHERE t.id = :tenantId
            ORDER BY u.created_at ASC
            LIMIT 1
            """, nativeQuery = true)
    Optional<TenantBillingProfileProjection> findBillingProfileByTenantId(@Param("tenantId") UUID tenantId);

    interface TenantBillingProfileProjection {
        String getShopName();
        String getDocument();
        String getPhone();
        String getOwnerEmail();
        String getOwnerName();
    }

    @Query("""
            SELECT s FROM TenantSubscription s
            WHERE s.billingExempt = false
              AND s.status = com.benchos.api.billing.SubscriptionStatus.TRIALING
              AND s.trialReminderSentAt IS NULL
              AND s.trialEndsAt IS NOT NULL
              AND s.trialEndsAt > :now
              AND s.trialEndsAt <= :threshold
            """)
    List<TenantSubscription> findTrialsDueForReminder(
            @Param("now") Instant now,
            @Param("threshold") Instant threshold
    );

    @Query("""
            SELECT s FROM TenantSubscription s
            WHERE s.billingExempt = false
              AND (
                    (s.status = com.benchos.api.billing.SubscriptionStatus.TRIALING AND s.trialEndsAt IS NOT NULL AND s.trialEndsAt <= :now)
                 OR (s.status = com.benchos.api.billing.SubscriptionStatus.PAST_DUE AND s.gracePeriodEndsAt IS NOT NULL AND s.gracePeriodEndsAt <= :now)
                 OR (s.status = com.benchos.api.billing.SubscriptionStatus.CANCELED AND (s.currentPeriodEnd IS NULL OR s.currentPeriodEnd <= :now))
              )
            """)
    List<TenantSubscription> findDueForExpiration(@Param("now") Instant now);
}
