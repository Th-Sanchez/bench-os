package com.benchos.api.customer.internal.service;

import com.benchos.api.customer.internal.entity.Customer;
import com.benchos.api.customer.internal.repository.CustomerRepository;
import com.benchos.api.shared.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort free geocoding service backed by OpenStreetMap Nominatim with in-memory caching.
 * Never fails customer persistence if the external service is unavailable or rate-limited.
 */
@Service
public class CustomerGeocodingService {

    private static final Logger log = LoggerFactory.getLogger(CustomerGeocodingService.class);
    private static final String NOMINATIM_ENDPOINT = "https://nominatim.openstreetmap.org/search";
    private static final String USER_AGENT = "BenchOS/1.0 (+https://benchos.app.br)";
    private static final Pattern CEP_PATTERN = Pattern.compile("\\b(\\d{5})-?(\\d{3})\\b");
    private static final long MISS_CACHE_TTL_MS = Duration.ofMinutes(10).toMillis();

    private final CustomerRepository customerRepository;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final HttpClient httpClient;
    private final ConcurrentHashMap<String, double[]> queryCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> missCache = new ConcurrentHashMap<>();

    public CustomerGeocodingService(
            CustomerRepository customerRepository,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            @Value("${benchos.geocoding.enabled:false}") boolean enabled
    ) {
        this.customerRepository = customerRepository;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .build();
    }

    @Async
    public void geocodeCustomerAsync(UUID tenantId, UUID customerId) {
        if (!enabled) {
            return;
        }
        geocodeCustomerNow(tenantId, customerId, false);
    }

    public boolean geocodeCustomerNow(UUID tenantId, UUID customerId, boolean politeDelayOnNetwork) {
        if (!enabled) {
            return false;
        }
        try {
            TenantContext.setCurrentTenant(tenantId);
            Customer target = transactionTemplate.execute(status ->
                    customerRepository.findByIdAndTenantIdAndDeletedAtIsNull(customerId, tenantId).orElse(null)
            );
            if (target == null || target.hasCoordinates() || !target.hasGeocodeableAddress()) {
                return false;
            }

            List<String> queries = buildCandidateQueries(target);
            for (String query : queries) {
                String cacheKey = query.toLowerCase(Locale.ROOT);
                double[] cached = queryCache.get(cacheKey);
                if (cached != null) {
                    return saveCoordinates(tenantId, customerId, cached[0], cached[1]);
                }

                Optional<double[]> resolved = fetchFromNominatim(query);
                if (politeDelayOnNetwork) {
                    try {
                        Thread.sleep(1050L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
                if (resolved.isPresent()) {
                    double[] coords = resolved.get();
                    queryCache.put(cacheKey, coords);
                    return saveCoordinates(tenantId, customerId, coords[0], coords[1]);
                }
            }
            return false;
        } catch (Exception ex) {
            log.debug("Geocoding skipped for customer {}: {}", customerId, ex.getMessage());
            return false;
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * Resolves a free-form workshop address (from TenantSettings.shopAddress) into lat/lng,
     * with in-memory hit & short-lived miss caching so repeated map loads stay instant.
     */
    public Optional<double[]> geocodeFreeformAddress(String rawAddress, String fallbackCity) {
        if (!enabled || rawAddress == null || rawAddress.isBlank()) {
            return Optional.empty();
        }
        List<String> queries = buildFreeformCandidateQueries(rawAddress, fallbackCity);
        long now = System.currentTimeMillis();
        for (String query : queries) {
            String cacheKey = query.toLowerCase(Locale.ROOT);
            double[] cached = queryCache.get(cacheKey);
            if (cached != null) {
                return Optional.of(cached);
            }
            Long missedAt = missCache.get(cacheKey);
            if (missedAt != null && (now - missedAt) < MISS_CACHE_TTL_MS) {
                continue;
            }
            Optional<double[]> resolved = fetchFromNominatim(query);
            if (resolved.isPresent()) {
                double[] coords = resolved.get();
                queryCache.put(cacheKey, coords);
                missCache.remove(cacheKey);
                return Optional.of(coords);
            }
            missCache.put(cacheKey, now);
        }
        return Optional.empty();
    }

    public void clearMissCache() {
        missCache.clear();
    }

    static List<String> buildFreeformCandidateQueries(String rawAddress, String fallbackCity) {
        List<String> queries = new ArrayList<>();
        String normalized = rawAddress.trim().replaceAll("\\s+", " ");
        boolean mentionsBrazil = normalized.toLowerCase(Locale.ROOT).contains("brasil")
                || normalized.toLowerCase(Locale.ROOT).contains("brazil");
        String withBrazil = mentionsBrazil ? normalized : normalized + ", Brasil";
        queries.add(withBrazil);

        if (fallbackCity != null && !fallbackCity.isBlank()) {
            String city = fallbackCity.trim();
            if (!normalized.toLowerCase(Locale.ROOT).contains(city.toLowerCase(Locale.ROOT))) {
                queries.add(normalized + ", " + city + ", Brasil");
            }
        }

        // Strip parenthetical complements or room/store suffixes that often confuse Nominatim
        String cleaned = normalized
                .replaceAll("\\([^)]*\\)", " ")
                .replaceAll("(?i)\\b(sala|loja|lj|sl|bloco|bl|andar|apto|ap|cj|conjunto)\\s*[\\w-]+", " ")
                .replaceAll("\\s*,\\s*,+", ", ")
                .replaceAll("\\s+", " ")
                .trim();
        if (!cleaned.isBlank() && !cleaned.equalsIgnoreCase(normalized)) {
            String cleanedWithBrazil = cleaned.toLowerCase(Locale.ROOT).contains("brasil")
                    ? cleaned
                    : cleaned + ", Brasil";
            queries.add(cleanedWithBrazil);
        }

        Matcher cepMatcher = CEP_PATTERN.matcher(normalized);
        if (cepMatcher.find()) {
            queries.add(cepMatcher.group(1) + "-" + cepMatcher.group(2) + ", Brasil");
        }
        return queries;
    }

    private boolean saveCoordinates(UUID tenantId, UUID customerId, double lat, double lng) {
        Boolean updated = transactionTemplate.execute(status -> {
            Optional<Customer> opt = customerRepository.findByIdAndTenantIdAndDeletedAtIsNull(customerId, tenantId);
            if (opt.isEmpty()) {
                return false;
            }
            Customer c = opt.get();
            c.updateCoordinates(lat, lng);
            customerRepository.save(c);
            return true;
        });
        return Boolean.TRUE.equals(updated);
    }

    private Optional<double[]> fetchFromNominatim(String query) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            URI uri = URI.create(NOMINATIM_ENDPOINT + "?format=json&limit=1&countrycodes=br&q=" + encoded);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(response.body());
            if (!root.isArray() || root.isEmpty()) {
                return Optional.empty();
            }
            JsonNode first = root.get(0);
            if (!first.has("lat") || !first.has("lon")) {
                return Optional.empty();
            }
            double lat = Double.parseDouble(first.get("lat").asString());
            double lon = Double.parseDouble(first.get("lon").asString());
            if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
                return Optional.empty();
            }
            return Optional.of(new double[]{lat, lon});
        } catch (Exception ex) {
            log.debug("Nominatim lookup failed for '{}': {}", query, ex.getMessage());
            return Optional.empty();
        }
    }

    static List<String> buildCandidateQueries(Customer customer) {
        List<String> queries = new ArrayList<>();
        String cityPart = joinNonBlank(", ", customer.getCity(), customer.getState());

        if (customer.getStreet() != null && !cityPart.isEmpty()) {
            String streetLine = joinNonBlank(" ", customer.getStreet(), customer.getStreetNumber());
            queries.add(joinNonBlank(", ", streetLine, customer.getNeighborhood(), cityPart, "Brasil"));
        }
        if (customer.getNeighborhood() != null) {
            queries.add(joinNonBlank(", ", customer.getNeighborhood(), cityPart, "Brasil"));
        }
        if (customer.getZipCode() != null && customer.getZipCode().length() == 8) {
            String formattedCep = customer.getZipCode().substring(0, 5) + "-" + customer.getZipCode().substring(5);
            queries.add(formattedCep + ", Brasil");
        }
        if (!cityPart.isEmpty()) {
            queries.add(cityPart + ", Brasil");
        }
        return queries;
    }

    private static String joinNonBlank(String delimiter, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(delimiter);
                }
                sb.append(part.trim());
            }
        }
        return sb.toString();
    }
}
