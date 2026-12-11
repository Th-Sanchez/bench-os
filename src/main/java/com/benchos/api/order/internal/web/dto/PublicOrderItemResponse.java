package com.benchos.api.order.internal.web.dto;

import com.benchos.api.order.ItemStatus;
import com.benchos.api.order.Voltage;
import com.benchos.api.order.internal.entity.IntakeChecklistEntry;
import com.benchos.api.order.internal.entity.ServiceOrderItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Sanitized customer-facing view of a service order item.
 */
public record PublicOrderItemResponse(
        int itemIndex,
        String tag,
        String applianceType,
        String brand,
        String model,
        Voltage voltage,
        String serialNumber,
        String accessories,
        List<IntakeChecklistEntry> intakeChecklist,
        String reportedIssue,
        ItemStatus status,
        String technicalDiagnosis,
        BigDecimal laborCost,
        BigDecimal discount,
        BigDecimal totalPrice,
        List<PublicQuotePartResponse> quoteParts,
        LocalDate estimatedCompletionDate,
        int warrantyDays,
        Instant approvedAt,
        Instant finishedAt,
        Instant deliveredAt,
        String deliverySignatureSvg,
        Instant discardedAt,
        List<PublicOrderItemPhotoResponse> photos,
        List<String> careTips,
        String selectedQuoteOptionLabel,
        List<PublicQuoteOptionResponse> quoteOptions
) {
    public static PublicOrderItemResponse from(
            ServiceOrderItem item,
            long orderNumber,
            List<PublicOrderItemPhotoResponse> photos,
            List<String> careTips
    ) {
        return from(item, orderNumber, photos, careTips, List.of());
    }

    public static PublicOrderItemResponse from(
            ServiceOrderItem item,
            long orderNumber,
            List<PublicOrderItemPhotoResponse> photos,
            List<String> careTips,
            List<PublicQuoteOptionResponse> quoteOptions
    ) {
        // Only reveal diagnosis, price, and quote options to the customer once the shop explicitly releases the quote (QUOTE_SENT or later)
        boolean quoteReleasedToCustomer = item.getStatus() != ItemStatus.RECEIVED
                && item.getStatus() != ItemStatus.DIAGNOSING;

        return new PublicOrderItemResponse(
                item.getItemIndex(),
                orderNumber + "-" + item.getItemIndex(),
                item.getApplianceType(),
                item.getBrand(),
                item.getModel(),
                item.getVoltage(),
                item.getSerialNumber(),
                item.getAccessories(),
                item.getIntakeChecklist(),
                item.getReportedIssue(),
                item.getStatus(),
                quoteReleasedToCustomer ? item.getTechnicalDiagnosis() : null,
                quoteReleasedToCustomer ? item.getLaborCost() : BigDecimal.ZERO.setScale(2),
                quoteReleasedToCustomer ? item.getDiscount() : BigDecimal.ZERO.setScale(2),
                quoteReleasedToCustomer ? item.getTotalPrice() : BigDecimal.ZERO.setScale(2),
                quoteReleasedToCustomer
                        ? item.getQuoteParts().stream().map(PublicQuotePartResponse::from).toList()
                        : List.of(),
                item.getEstimatedCompletionDate(),
                item.getWarrantyDays(),
                item.getApprovedAt(),
                item.getFinishedAt(),
                item.getDeliveredAt(),
                item.getDeliverySignatureSvg(),
                item.getDiscardedAt(),
                photos,
                careTips == null ? List.of() : List.copyOf(careTips),
                quoteReleasedToCustomer ? item.getSelectedQuoteOptionLabel() : null,
                quoteReleasedToCustomer && quoteOptions != null ? List.copyOf(quoteOptions) : List.of()
        );
    }
}
