package com.benchos.api.order.internal.web;

import com.benchos.api.order.internal.service.OrderItemLifecycleService;
import com.benchos.api.order.internal.service.ServiceOrderService;
import com.benchos.api.order.internal.web.dto.AssignTechnicianRequest;
import com.benchos.api.order.internal.web.dto.CreateWarrantyReturnRequest;
import com.benchos.api.order.internal.web.dto.DeliverItemRequest;
import com.benchos.api.order.internal.web.dto.ServiceOrderItemResponse;
import com.benchos.api.order.internal.web.dto.ServiceOrderResponse;
import com.benchos.api.order.internal.web.dto.TransitionItemStatusRequest;
import com.benchos.api.order.internal.web.dto.UpdateEstimatedCompletionDateRequest;
import com.benchos.api.order.internal.web.dto.UpdateItemQuoteRequest;
import com.benchos.api.order.internal.web.dto.WhatsappLinkResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders/{orderId}/items/{itemId}")
public class OrderItemLifecycleController {

    private final OrderItemLifecycleService lifecycleService;
    private final ServiceOrderService serviceOrderService;

    public OrderItemLifecycleController(
            OrderItemLifecycleService lifecycleService,
            ServiceOrderService serviceOrderService
    ) {
        this.lifecycleService = lifecycleService;
        this.serviceOrderService = serviceOrderService;
    }

    @PatchMapping("/quote")
    @PreAuthorize("hasAnyRole('OWNER', 'TECHNICIAN')")
    public ServiceOrderItemResponse updateQuote(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateItemQuoteRequest request
    ) {
        return lifecycleService.updateQuote(orderId, itemId, request);
    }

    @PatchMapping("/technician")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public ServiceOrderItemResponse assignTechnician(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId,
            @Valid @RequestBody AssignTechnicianRequest request
    ) {
        return lifecycleService.assignTechnician(orderId, itemId, request);
    }

    @PatchMapping("/estimated-completion-date")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public ServiceOrderItemResponse updateEstimatedCompletionDate(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId,
            @Valid @RequestBody(required = false) UpdateEstimatedCompletionDateRequest request
    ) {
        return lifecycleService.updateEstimatedCompletionDate(orderId, itemId, request);
    }

    @PostMapping("/status")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public ServiceOrderItemResponse transitionStatus(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId,
            @Valid @RequestBody TransitionItemStatusRequest request
    ) {
        return lifecycleService.transitionStatus(orderId, itemId, request);
    }

    @PostMapping("/deliver")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public ServiceOrderItemResponse deliverItem(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId,
            @Valid @RequestBody(required = false) DeliverItemRequest request
    ) {
        return lifecycleService.deliverItem(orderId, itemId, request);
    }

    @PostMapping("/warranty-return")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public ServiceOrderResponse openWarrantyReturn(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId,
            @Valid @RequestBody CreateWarrantyReturnRequest request
    ) {
        return serviceOrderService.openWarrantyReturn(orderId, itemId, request);
    }

    @GetMapping("/whatsapp-link")
    @PreAuthorize("hasAnyRole('OWNER', 'ATTENDANT', 'TECHNICIAN')")
    public WhatsappLinkResponse getWhatsappLink(
            @PathVariable UUID orderId,
            @PathVariable UUID itemId
    ) {
        return lifecycleService.generateWhatsappLink(orderId, itemId);
    }
}
