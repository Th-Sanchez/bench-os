package com.benchos.api.billing.internal.web;

import com.benchos.api.billing.internal.service.BillingManagementService;
import com.benchos.api.billing.internal.service.SubscriptionService;
import com.benchos.api.billing.internal.web.dto.ChangePlanRequest;
import com.benchos.api.billing.internal.web.dto.CheckoutRequest;
import com.benchos.api.billing.internal.web.dto.CheckoutResponse;
import com.benchos.api.billing.internal.web.dto.InvoiceResponse;
import com.benchos.api.billing.internal.web.dto.SubscriptionResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {

    private final SubscriptionService subscriptionService;
    private final BillingManagementService billingManagementService;

    public BillingController(
            SubscriptionService subscriptionService,
            BillingManagementService billingManagementService
    ) {
        this.subscriptionService = subscriptionService;
        this.billingManagementService = billingManagementService;
    }

    @GetMapping("/subscription")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public SubscriptionResponse getCurrentSubscription() {
        return SubscriptionResponse.from(subscriptionService.getCurrentTenantSubscription());
    }

    @PostMapping("/checkout")
    @PreAuthorize("hasRole('OWNER')")
    public CheckoutResponse startCheckout(@Valid @RequestBody CheckoutRequest request) {
        return billingManagementService.startCheckout(request.planCode(), request.billingMethod());
    }

    @PostMapping("/change-plan")
    @PreAuthorize("hasRole('OWNER')")
    public SubscriptionResponse changePlan(@Valid @RequestBody ChangePlanRequest request) {
        return billingManagementService.changePlan(request.planCode(), request.billingMethod());
    }

    @PostMapping("/cancel")
    @PreAuthorize("hasRole('OWNER')")
    public SubscriptionResponse cancelSubscription() {
        return billingManagementService.cancelSubscription();
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasRole('OWNER')")
    public List<InvoiceResponse> listInvoices() {
        return billingManagementService.listInvoices();
    }
}
