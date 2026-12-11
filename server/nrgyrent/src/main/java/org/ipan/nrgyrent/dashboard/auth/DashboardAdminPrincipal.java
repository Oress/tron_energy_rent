package org.ipan.nrgyrent.dashboard.auth;

import java.time.Instant;

public record DashboardAdminPrincipal(
        Long telegramId,
        String username,
        String firstName,
        Instant sessionExpiresAt
) {
}
