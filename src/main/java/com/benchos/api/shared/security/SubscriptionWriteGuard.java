package com.benchos.api.shared.security;

import java.util.Optional;
import java.util.UUID;

/**
 * Decoupled SPI checked by {@link SubscriptionEnforcementFilter} so the {@code shared} module
 * enforces soft read-only mode on expired subscriptions without creating a dependency cycle on {@code billing}.
 */
public interface SubscriptionWriteGuard {

    Optional<WriteBlock> checkWriteAccess(UUID tenantId);

    record WriteBlock(String code, String detail) {
    }
}
