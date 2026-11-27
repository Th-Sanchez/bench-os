package com.benchos.api.billing.internal.web;

import com.benchos.api.billing.internal.service.SubscriptionService;
import com.benchos.api.billing.internal.web.dto.SubscriptionResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {

    private final SubscriptionService subscriptionService;

    public BillingController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/subscription")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public SubscriptionResponse getCurrentSubscription() {
        return SubscriptionResponse.from(subscriptionService.getCurrentTenantSubscription());
    }
}
