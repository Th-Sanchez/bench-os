package com.benchos.api.customer.internal.service;

import com.benchos.api.customer.CustomerQuery;
import com.benchos.api.customer.CustomerSnapshot;
import com.benchos.api.customer.internal.entity.Customer;
import com.benchos.api.customer.internal.repository.CustomerRepository;
import com.benchos.api.customer.internal.web.dto.BatchImportCustomersRequest;
import com.benchos.api.customer.internal.web.dto.BatchImportCustomersResponse;
import com.benchos.api.customer.internal.web.dto.CreateCustomerRequest;
import com.benchos.api.customer.internal.web.dto.CustomerOriginsResponse;
import com.benchos.api.customer.internal.web.dto.CustomerResponse;
import com.benchos.api.customer.internal.web.dto.GeocodeMissingResultResponse;
import com.benchos.api.customer.internal.web.dto.UpdateCustomerRequest;
import com.benchos.api.iam.TenantSettingsQuery;
import com.benchos.api.iam.TenantSettingsSnapshot;
import com.benchos.api.shared.exception.BusinessRuleException;
import com.benchos.api.shared.exception.ConflictException;
import com.benchos.api.shared.exception.ResourceNotFoundException;
import com.benchos.api.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CustomerService implements CustomerQuery {

    private static final int MAX_BACKFILL_GEOCODE_BATCH = 15;

    private final CustomerRepository customerRepository;
    private final CustomerGeocodingService geocodingService;
    private final TenantSettingsQuery tenantSettingsQuery;

    public CustomerService(
            CustomerRepository customerRepository,
            CustomerGeocodingService geocodingService,
            TenantSettingsQuery tenantSettingsQuery
    ) {
        this.customerRepository = customerRepository;
        this.geocodingService = geocodingService;
        this.tenantSettingsQuery = tenantSettingsQuery;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerSnapshot> findActiveById(UUID customerId, UUID tenantId) {
        return customerRepository.findByIdAndTenantIdAndDeletedAtIsNull(customerId, tenantId)
                .map(CustomerService::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CustomerSnapshot> findAllByIds(Collection<UUID> customerIds, UUID tenantId) {
        if (customerIds == null || customerIds.isEmpty()) {
            return Map.of();
        }
        return customerRepository.findAllByIdInAndTenantId(customerIds, tenantId)
                .stream()
                .map(CustomerService::toSnapshot)
                .collect(Collectors.toMap(CustomerSnapshot::id, Function.identity()));
    }

    private static CustomerSnapshot toSnapshot(Customer customer) {
        return new CustomerSnapshot(
                customer.getId(),
                customer.getTenantId(),
                customer.getName(),
                customer.getPhone()
        );
    }

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        UUID tenantId = TenantContext.requireCurrentTenant();
        String normalizedPhone = Customer.normalizePhone(request.phone());

        if (customerRepository.existsByTenantIdAndPhoneAndDeletedAtIsNull(tenantId, normalizedPhone)) {
            throw new ConflictException("A customer with this phone number already exists");
        }

        Customer customer = customerRepository.save(
                new Customer(
                        tenantId,
                        request.name(),
                        normalizedPhone,
                        request.document(),
                        request.notes(),
                        request.zipCode(),
                        request.street(),
                        request.streetNumber(),
                        request.addressComplement(),
                        request.neighborhood(),
                        request.city(),
                        request.state(),
                        request.latitude(),
                        request.longitude()
                )
        );
        scheduleGeocodingAfterCommitIfNeeded(tenantId, customer);
        return CustomerResponse.from(customer);
    }

    @Transactional
    public BatchImportCustomersResponse batchImportCustomers(BatchImportCustomersRequest request) {
        UUID tenantId = TenantContext.requireCurrentTenant();

        record NormalizedEntry(CreateCustomerRequest source, String normalizedPhone) {
        }

        List<NormalizedEntry> validCandidates = new ArrayList<>();
        Set<String> candidatePhones = new HashSet<>();
        int invalidSkipped = 0;

        for (CreateCustomerRequest item : request.customers()) {
            try {
                String normalizedPhone = Customer.normalizePhone(item.phone());
                validCandidates.add(new NormalizedEntry(item, normalizedPhone));
                candidatePhones.add(normalizedPhone);
            } catch (BusinessRuleException ex) {
                invalidSkipped++;
            }
        }

        Set<String> seenPhones = candidatePhones.isEmpty()
                ? new HashSet<>()
                : new HashSet<>(customerRepository.findActivePhonesByTenantIdAndPhoneIn(tenantId, candidatePhones));

        List<Customer> toSave = new ArrayList<>();
        int duplicatesSkipped = 0;

        for (NormalizedEntry candidate : validCandidates) {
            if (!seenPhones.add(candidate.normalizedPhone())) {
                duplicatesSkipped++;
                continue;
            }
            CreateCustomerRequest src = candidate.source();
            toSave.add(new Customer(tenantId, src.name(), candidate.normalizedPhone(), src.document(), src.notes()));
        }

        List<CustomerResponse> saved = toSave.isEmpty()
                ? List.of()
                : customerRepository.saveAll(toSave).stream()
                        .map(CustomerResponse::from)
                        .toList();

        return new BatchImportCustomersResponse(saved.size(), duplicatesSkipped, invalidSkipped, saved);
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> searchCustomers(String query) {
        UUID tenantId = TenantContext.requireCurrentTenant();
        List<Customer> customers;

        if (query == null || query.isBlank()) {
            customers = customerRepository.findAllByTenantIdAndDeletedAtIsNullOrderByNameAscCreatedAtDesc(tenantId);
        } else {
            String trimmedQuery = query.trim();
            String phoneDigits = Customer.extractDigits(trimmedQuery);
            if (phoneDigits.isEmpty()) {
                customers = customerRepository.searchActiveByName(tenantId, trimmedQuery);
            } else {
                customers = customerRepository.searchActiveByNameOrPhone(tenantId, trimmedQuery, phoneDigits);
            }
        }

        return customers.stream()
                .map(CustomerResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(UUID customerId) {
        UUID tenantId = TenantContext.requireCurrentTenant();
        Customer customer = findActiveOrThrow(customerId, tenantId);
        return CustomerResponse.from(customer);
    }

    @Transactional
    public CustomerResponse updateCustomer(UUID customerId, UpdateCustomerRequest request) {
        UUID tenantId = TenantContext.requireCurrentTenant();
        Customer customer = findActiveOrThrow(customerId, tenantId);
        String normalizedPhone = Customer.normalizePhone(request.phone());

        if (customerRepository.existsByTenantIdAndPhoneAndDeletedAtIsNullAndIdNot(tenantId, normalizedPhone, customerId)) {
            throw new ConflictException("A customer with this phone number already exists");
        }

        customer.update(
                request.name(),
                normalizedPhone,
                request.document(),
                request.notes(),
                request.zipCode(),
                request.street(),
                request.streetNumber(),
                request.addressComplement(),
                request.neighborhood(),
                request.city(),
                request.state(),
                request.latitude(),
                request.longitude()
        );
        Customer saved = customerRepository.save(customer);
        scheduleGeocodingAfterCommitIfNeeded(tenantId, saved);
        return CustomerResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public CustomerOriginsResponse getCustomerOrigins() {
        UUID tenantId = TenantContext.requireCurrentTenant();
        List<Customer> all = customerRepository.findAllByTenantIdAndDeletedAtIsNullOrderByNameAscCreatedAtDesc(tenantId);

        int totalCustomers = all.size();
        int customersWithAddress = 0;
        int mappedCustomers = 0;
        int unmappedWithAddress = 0;

        record NeighborhoodAcc(
                String displayNeighborhood,
                String displayCity,
                String displayState,
                int[] count,
                double[] latSum,
                double[] lngSum,
                int[] coordCount
        ) {
        }

        record CityAcc(
                String displayCity,
                String displayState,
                int[] count
        ) {
        }

        Map<String, NeighborhoodAcc> neighborhoodMap = new LinkedHashMap<>();
        Map<String, CityAcc> cityMap = new LinkedHashMap<>();
        List<CustomerOriginsResponse.CustomerGeoPoint> points = new ArrayList<>();

        for (Customer c : all) {
            boolean hasAddr = c.hasGeocodeableAddress();
            boolean hasCoords = c.hasCoordinates();
            if (hasAddr) {
                customersWithAddress++;
                if (!hasCoords) {
                    unmappedWithAddress++;
                }
            }
            if (hasCoords) {
                mappedCustomers++;
                points.add(new CustomerOriginsResponse.CustomerGeoPoint(
                        c.getId(),
                        c.getName(),
                        c.getPhone(),
                        c.getNeighborhood(),
                        c.getCity(),
                        c.getState(),
                        c.getFormattedAddress(),
                        c.getLatitude(),
                        c.getLongitude()
                ));
            }

            if (c.getNeighborhood() != null) {
                String nKey = normalizeGroupKey(c.getNeighborhood()) + "|"
                        + normalizeGroupKey(c.getCity()) + "|"
                        + normalizeGroupKey(c.getState());
                NeighborhoodAcc acc = neighborhoodMap.computeIfAbsent(nKey, k -> new NeighborhoodAcc(
                        c.getNeighborhood(),
                        c.getCity(),
                        c.getState(),
                        new int[]{0},
                        new double[]{0.0},
                        new double[]{0.0},
                        new int[]{0}
                ));
                acc.count()[0]++;
                if (hasCoords) {
                    acc.latSum()[0] += c.getLatitude();
                    acc.lngSum()[0] += c.getLongitude();
                    acc.coordCount()[0]++;
                }
            }

            if (c.getCity() != null) {
                String cKey = normalizeGroupKey(c.getCity()) + "|" + normalizeGroupKey(c.getState());
                CityAcc cAcc = cityMap.computeIfAbsent(cKey, k -> new CityAcc(
                        c.getCity(),
                        c.getState(),
                        new int[]{0}
                ));
                cAcc.count()[0]++;
            }
        }

        int shareDenominator = customersWithAddress > 0 ? customersWithAddress : totalCustomers;

        List<CustomerOriginsResponse.NeighborhoodSummary> neighborhoods = neighborhoodMap.values().stream()
                .map(acc -> new CustomerOriginsResponse.NeighborhoodSummary(
                        acc.displayNeighborhood(),
                        acc.displayCity(),
                        acc.displayState(),
                        acc.count()[0],
                        shareDenominator > 0
                                ? Math.round((acc.count()[0] * 1000.0) / shareDenominator) / 10.0
                                : 0.0,
                        acc.coordCount()[0] > 0 ? acc.latSum()[0] / acc.coordCount()[0] : null,
                        acc.coordCount()[0] > 0 ? acc.lngSum()[0] / acc.coordCount()[0] : null
                ))
                .sorted(Comparator.comparingInt(CustomerOriginsResponse.NeighborhoodSummary::customerCount).reversed()
                        .thenComparing(CustomerOriginsResponse.NeighborhoodSummary::neighborhood, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<CustomerOriginsResponse.CitySummary> cities = cityMap.values().stream()
                .map(acc -> new CustomerOriginsResponse.CitySummary(
                        acc.displayCity(),
                        acc.displayState(),
                        acc.count()[0],
                        shareDenominator > 0
                                ? Math.round((acc.count()[0] * 1000.0) / shareDenominator) / 10.0
                                : 0.0
                ))
                .sorted(Comparator.comparingInt(CustomerOriginsResponse.CitySummary::customerCount).reversed()
                        .thenComparing(CustomerOriginsResponse.CitySummary::city, String.CASE_INSENSITIVE_ORDER))
                .toList();

        CustomerOriginsResponse.WorkshopLocation workshop = resolveWorkshopLocation(tenantId);

        return new CustomerOriginsResponse(
                totalCustomers,
                customersWithAddress,
                mappedCustomers,
                unmappedWithAddress,
                workshop,
                neighborhoods,
                cities,
                points
        );
    }

    private CustomerOriginsResponse.WorkshopLocation resolveWorkshopLocation(UUID tenantId) {
        try {
            TenantSettingsSnapshot settings = tenantSettingsQuery.getSettings(tenantId);
            String shopName = tenantSettingsQuery.getShopName(tenantId);
            String shopAddress = settings.shopAddress();
            Double lat = null;
            Double lng = null;
            if (shopAddress != null && !shopAddress.isBlank()) {
                Optional<double[]> coords = geocodingService.geocodeFreeformAddress(
                        shopAddress,
                        settings.pixReceiverCity()
                );
                if (coords.isPresent()) {
                    lat = coords.get()[0];
                    lng = coords.get()[1];
                }
            }
            return new CustomerOriginsResponse.WorkshopLocation(shopName, shopAddress, lat, lng);
        } catch (Exception ex) {
            return null;
        }
    }

    public GeocodeMissingResultResponse geocodeMissingCustomers() {
        UUID tenantId = TenantContext.requireCurrentTenant();
        geocodingService.clearMissCache();
        List<Customer> unmapped = customerRepository
                .findAllByTenantIdAndDeletedAtIsNullOrderByNameAscCreatedAtDesc(tenantId)
                .stream()
                .filter(c -> !c.hasCoordinates() && c.hasGeocodeableAddress())
                .toList();

        int processed = 0;
        int geocoded = 0;
        for (Customer c : unmapped) {
            if (processed >= MAX_BACKFILL_GEOCODE_BATCH) {
                break;
            }
            processed++;
            if (geocodingService.geocodeCustomerNow(tenantId, c.getId(), true)) {
                geocoded++;
            }
        }
        int remaining = Math.max(0, unmapped.size() - geocoded);
        return new GeocodeMissingResultResponse(geocoded, remaining);
    }

    private void scheduleGeocodingAfterCommitIfNeeded(UUID tenantId, Customer customer) {
        if (customer.hasCoordinates() || !customer.hasGeocodeableAddress()) {
            return;
        }
        UUID customerId = customer.getId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    geocodingService.geocodeCustomerAsync(tenantId, customerId);
                }
            });
        } else {
            geocodingService.geocodeCustomerAsync(tenantId, customerId);
        }
    }

    private static String normalizeGroupKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public void deleteCustomer(UUID customerId) {
        UUID tenantId = TenantContext.requireCurrentTenant();
        Customer customer = findActiveOrThrow(customerId, tenantId);
        customer.softDelete();
        customerRepository.save(customer);
    }

    private Customer findActiveOrThrow(UUID customerId, UUID tenantId) {
        return customerRepository.findByIdAndTenantIdAndDeletedAtIsNull(customerId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }
}
