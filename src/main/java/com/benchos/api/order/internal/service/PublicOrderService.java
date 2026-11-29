package com.benchos.api.order.internal.service;

import com.benchos.api.customer.CustomerQuery;
import com.benchos.api.customer.CustomerSnapshot;
import com.benchos.api.iam.TenantSettingsQuery;
import com.benchos.api.iam.TenantSettingsSnapshot;
import com.benchos.api.order.ItemStatus;
import com.benchos.api.order.PublicQuoteRespondedEvent;
import com.benchos.api.order.internal.entity.ItemPhoto;
import com.benchos.api.order.internal.entity.QuoteOption;
import com.benchos.api.order.internal.entity.ServiceOrder;
import com.benchos.api.order.internal.entity.ServiceOrderItem;
import com.benchos.api.order.internal.repository.ItemPhotoRepository;
import com.benchos.api.order.internal.repository.QuoteOptionRepository;
import com.benchos.api.order.internal.repository.ServiceOrderItemRepository;
import com.benchos.api.order.internal.repository.ServiceOrderRepository;
import com.benchos.api.order.internal.web.dto.PublicOrderItemPhotoResponse;
import com.benchos.api.order.internal.web.dto.PublicOrderResponse;
import com.benchos.api.order.internal.web.dto.PublicQuoteOptionResponse;
import com.benchos.api.order.internal.web.dto.SubmitOrderRatingRequest;
import com.benchos.api.shared.exception.BusinessRuleException;
import com.benchos.api.shared.exception.ResourceNotFoundException;
import com.benchos.api.shared.pix.PixBrCodeGenerator;
import com.benchos.api.shared.storage.ObjectStorageService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PublicOrderService {

    private final ServiceOrderRepository serviceOrderRepository;
    private final ServiceOrderItemRepository serviceOrderItemRepository;
    private final ItemPhotoRepository itemPhotoRepository;
    private final QuoteOptionRepository quoteOptionRepository;
    private final EstimatedCompletionDateResolver estimatedCompletionDateResolver;
    private final TenantSettingsQuery tenantSettingsQuery;
    private final CustomerQuery customerQuery;
    private final ObjectStorageService objectStorageService;
    private final ApplicationEventPublisher eventPublisher;

    public PublicOrderService(
            ServiceOrderRepository serviceOrderRepository,
            ServiceOrderItemRepository serviceOrderItemRepository,
            ItemPhotoRepository itemPhotoRepository,
            QuoteOptionRepository quoteOptionRepository,
            EstimatedCompletionDateResolver estimatedCompletionDateResolver,
            TenantSettingsQuery tenantSettingsQuery,
            CustomerQuery customerQuery,
            ObjectStorageService objectStorageService,
            ApplicationEventPublisher eventPublisher
    ) {
        this.serviceOrderRepository = serviceOrderRepository;
        this.serviceOrderItemRepository = serviceOrderItemRepository;
        this.itemPhotoRepository = itemPhotoRepository;
        this.quoteOptionRepository = quoteOptionRepository;
        this.estimatedCompletionDateResolver = estimatedCompletionDateResolver;
        this.tenantSettingsQuery = tenantSettingsQuery;
        this.customerQuery = customerQuery;
        this.objectStorageService = objectStorageService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public PublicOrderResponse getPublicOrder(UUID publicToken) {
        ServiceOrder order = findOrderOrThrow(publicToken);
        return buildPublicResponse(order);
    }

    @Transactional
    public PublicOrderResponse approveItem(UUID publicToken, int itemIndex) {
        return approveItem(publicToken, itemIndex, null);
    }

    @Transactional
    public PublicOrderResponse approveItem(UUID publicToken, int itemIndex, UUID quoteOptionId) {
        ServiceOrderItem item = findItemForUpdateOrThrow(publicToken, itemIndex);

        if (item.getStatus() != ItemStatus.QUOTE_SENT) {
            throw new BusinessRuleException(
                    "Quote approval is only available while the item is awaiting decision (QUOTE_SENT)"
            );
        }

        Instant now = Instant.now();
        List<QuoteOption> options = quoteOptionRepository
                .findAllByTenantIdAndServiceOrderItemIdOrderByOptionIndexAsc(item.getTenantId(), item.getId());
        if (!options.isEmpty()) {
            QuoteOption chosen;
            if (quoteOptionId != null) {
                chosen = options.stream()
                        .filter(opt -> opt.getId().equals(quoteOptionId))
                        .findFirst()
                        .orElseThrow(() -> new BusinessRuleException("Selected quote option not found for this item"));
            } else {
                chosen = options.stream()
                        .filter(QuoteOption::isRecommended)
                        .findFirst()
                        .orElse(options.getFirst());
            }
            item.applySelectedQuoteOption(chosen, now);
        }

        TenantSettingsSnapshot settings = tenantSettingsQuery.getSettings(item.getTenantId());
        LocalDate estimatedDate = estimatedCompletionDateResolver.resolveForApproval(
                settings,
                item.getTenantId(),
                item.getId()
        );
        item.transitionTo(ItemStatus.APPROVED, estimatedDate, null, now);
        serviceOrderItemRepository.saveAndFlush(item);

        ServiceOrder order = findOrderOrThrow(publicToken);
        publishQuoteRespondedEvent(order, item, true, now);
        return buildPublicResponse(order);
    }

    @Transactional
    public PublicOrderResponse rejectItem(UUID publicToken, int itemIndex) {
        ServiceOrderItem item = findItemForUpdateOrThrow(publicToken, itemIndex);

        if (item.getStatus() != ItemStatus.QUOTE_SENT) {
            throw new BusinessRuleException(
                    "Quote rejection is only available while the item is awaiting decision (QUOTE_SENT)"
            );
        }

        Instant now = Instant.now();
        item.transitionTo(ItemStatus.REJECTED, null, null, now);
        serviceOrderItemRepository.saveAndFlush(item);

        ServiceOrder order = findOrderOrThrow(publicToken);
        publishQuoteRespondedEvent(order, item, false, now);
        return buildPublicResponse(order);
    }

    @Transactional
    public PublicOrderResponse submitRating(UUID publicToken, SubmitOrderRatingRequest request) {
        ServiceOrder order = serviceOrderRepository.findForUpdateByPublicToken(publicToken)
                .orElseThrow(() -> new ResourceNotFoundException("Service order not found"));

        order.submitCustomerRating(request.rating(), request.feedback(), Instant.now());
        serviceOrderRepository.saveAndFlush(order);

        return buildPublicResponse(order);
    }

    private void publishQuoteRespondedEvent(
            ServiceOrder order,
            ServiceOrderItem item,
            boolean approved,
            Instant respondedAt
    ) {
        String customerName = customerQuery.findActiveById(order.getCustomerId(), order.getTenantId())
                .map(CustomerSnapshot::name)
                .orElse("Cliente");

        eventPublisher.publishEvent(new PublicQuoteRespondedEvent(
                order.getTenantId(),
                order.getId(),
                item.getId(),
                order.getOrderNumber(),
                item.getItemIndex(),
                item.getTag(),
                item.getApplianceDisplayName(),
                customerName,
                approved,
                item.getTotalPrice(),
                respondedAt
        ));
    }

    private ServiceOrder findOrderOrThrow(UUID publicToken) {
        return serviceOrderRepository.findWithItemsByPublicToken(publicToken)
                .orElseThrow(() -> new ResourceNotFoundException("Service order not found"));
    }

    private ServiceOrderItem findItemForUpdateOrThrow(UUID publicToken, int itemIndex) {
        return serviceOrderItemRepository.findForUpdateByPublicTokenAndItemIndex(publicToken, itemIndex)
                .orElseThrow(() -> new ResourceNotFoundException("Service order item not found"));
    }

    private PublicOrderResponse buildPublicResponse(ServiceOrder order) {
        String shopName = tenantSettingsQuery.getShopName(order.getTenantId());
        String shopPhone = tenantSettingsQuery.getShopPhone(order.getTenantId());
        TenantSettingsSnapshot settings = tenantSettingsQuery.getSettings(order.getTenantId());

        List<UUID> itemIds = order.getItems().stream().map(ServiceOrderItem::getId).toList();
        Map<UUID, List<PublicOrderItemPhotoResponse>> photosByItemId = itemIds.isEmpty()
                ? Map.of()
                : itemPhotoRepository
                        .findAllByTenantIdAndServiceOrderItemIdInOrderByCreatedAtAsc(order.getTenantId(), itemIds)
                        .stream()
                        .collect(Collectors.groupingBy(
                                ItemPhoto::getServiceOrderItemId,
                                Collectors.mapping(
                                        photo -> PublicOrderItemPhotoResponse.from(
                                                photo,
                                                objectStorageService.generateDownloadUrl(photo.getStorageKey())
                                        ),
                                        Collectors.toList()
                                )
                        ));

        BigDecimal readyTotal = order.getItems().stream()
                .filter(item -> item.getStatus() == ItemStatus.READY_FOR_PICKUP)
                .map(ServiceOrderItem::getTotalPrice)
                .filter(price -> price != null && price.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal pixAmount = null;
        String pixPayload = null;
        String pixQrSvg = null;
        if (settings.pixKey() != null && !settings.pixKey().isBlank() && readyTotal.compareTo(BigDecimal.ZERO) > 0) {
            String receiverName = (settings.pixReceiverName() != null && !settings.pixReceiverName().isBlank())
                    ? settings.pixReceiverName()
                    : shopName;
            String receiverCity = (settings.pixReceiverCity() != null && !settings.pixReceiverCity().isBlank())
                    ? settings.pixReceiverCity()
                    : "BRASIL";
            pixAmount = readyTotal;
            pixPayload = PixBrCodeGenerator.generate(
                    settings.pixKey(),
                    receiverName,
                    receiverCity,
                    readyTotal,
                    "OS" + order.getOrderNumber()
            );
            pixQrSvg = PixBrCodeGenerator.renderQrSvg(pixPayload);
        }

        Map<UUID, List<String>> careTipsByItemId = order.getItems().stream()
                .filter(item -> item.getStatus() == ItemStatus.DELIVERED)
                .collect(Collectors.toMap(
                        ServiceOrderItem::getId,
                        item -> resolveCareTipsForAppliance(settings.careTipsTemplates(), item.getApplianceType())
                ));

        Map<UUID, List<PublicQuoteOptionResponse>> quoteOptionsByItemId = itemIds.isEmpty()
                ? Map.of()
                : quoteOptionRepository
                        .findAllByTenantIdAndServiceOrderItemIdInOrderByServiceOrderItemIdAscOptionIndexAsc(
                                order.getTenantId(),
                                itemIds
                        )
                        .stream()
                        .collect(Collectors.groupingBy(
                                QuoteOption::getServiceOrderItemId,
                                Collectors.mapping(PublicQuoteOptionResponse::from, Collectors.toList())
                        ));

        return PublicOrderResponse.from(
                order,
                shopName,
                shopPhone,
                settings.shopLogoDataUrl(),
                settings.shopAddress(),
                settings.businessHours(),
                settings.warrantyTerms(),
                settings.googleReviewUrl(),
                pixAmount,
                pixPayload,
                pixQrSvg,
                photosByItemId,
                careTipsByItemId,
                quoteOptionsByItemId
        );
    }

    private static List<String> resolveCareTipsForAppliance(
            Map<String, List<String>> templates,
            String applianceType
    ) {
        if (templates == null || templates.isEmpty() || applianceType == null || applianceType.isBlank()) {
            return List.of();
        }
        String normalized = applianceType.trim().toLowerCase();
        for (Map.Entry<String, List<String>> entry : templates.entrySet()) {
            if (entry.getKey() != null && entry.getKey().trim().toLowerCase().equals(normalized)) {
                return entry.getValue() == null ? List.of() : entry.getValue();
            }
        }
        return List.of();
    }
}
