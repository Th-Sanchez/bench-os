package com.benchos.api.billing.internal.repository;

import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.internal.entity.BillingWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface BillingWebhookEventRepository extends JpaRepository<BillingWebhookEvent, UUID> {

    boolean existsByProviderAndExternalEventId(BillingProvider provider, String externalEventId);
}
