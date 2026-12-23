package org.ipan.nrgyrent.dashboard.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ipan.nrgyrent.cron.UsdtDepositOrchestrator;
import org.ipan.nrgyrent.cron.UsdtDepositRetryClaimService;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositDto;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositRetryOptionsResponse;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositRetryProviderOptionDto;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.RetryDepositResponse;
import org.ipan.nrgyrent.dashboard.auth.DashboardAdminPrincipal;
import org.ipan.nrgyrent.domain.model.UsdtExchangeProvider;
import org.ipan.nrgyrent.domain.service.UsdtExchangeSettingsService;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardDepositActionsService {
    private final UsdtDepositRetryClaimService claimService;
    private final UsdtDepositOrchestrator orchestrator;
    private final UsdtExchangeSettingsService exchangeSettings;
    private final DashboardAnalyticsRepository analyticsRepository;

    public static class InvalidProviderException extends RuntimeException {
        public InvalidProviderException(String message) {
            super(message);
        }
    }

    public DepositRetryOptionsResponse getRetryOptions() {
        String defaultProvider = null;
        try {
            defaultProvider = exchangeSettings.currentProvider().name();
        } catch (Exception e) {
            logger.warn("Could not load default USDT exchange provider setting", e);
        }

        List<DepositRetryProviderOptionDto> providers = Arrays.stream(UsdtExchangeProvider.values())
                .map(provider -> {
                    String unavailableReason = claimService.getProviderUnavailableReason(provider);
                    return new DepositRetryProviderOptionDto(
                            provider.name(),
                            providerLabel(provider),
                            unavailableReason == null,
                            unavailableReason
                    );
                })
                .toList();

        return new DepositRetryOptionsResponse(defaultProvider, providers);
    }

    public RetryDepositResponse retryDeposit(
            Long depositId,
            String rawProvider,
            DashboardAdminPrincipal principal
    ) {
        UsdtExchangeProvider targetProvider = parseProvider(rawProvider);
        Long adminTelegramId = principal == null ? null : principal.telegramId();
        String adminUsername = principal == null ? null : principal.username();

        // Commits the state transition & field reset inside a pessimistic lock BEFORE async dispatch.
        UsdtDepositRetryClaimService.ClaimResult claim = claimService.claimForManualRetry(
                depositId,
                targetProvider,
                adminTelegramId,
                adminUsername
        );

        orchestrator.executeClaimedManualRetryAsync(depositId);

        DepositDto updatedDeposit = null;
        try {
            updatedDeposit = analyticsRepository.findDepositById(depositId).orElse(null);
        } catch (Exception e) {
            logger.warn("Could not reload deposit DTO after manual retry dispatch: depositId={}", depositId, e);
        }

        String message = "Депозит #" + depositId + " перезапущен через " + providerLabel(targetProvider);
        return new RetryDepositResponse(
                updatedDeposit,
                claim.previousProvider() == null ? null : claim.previousProvider().name(),
                claim.previousStatus() == null ? null : claim.previousStatus().name(),
                targetProvider.name(),
                message
        );
    }

    static UsdtExchangeProvider parseProvider(String rawProvider) {
        if (rawProvider == null || rawProvider.isBlank()) {
            throw new InvalidProviderException("Укажите провайдера обмена");
        }
        try {
            return UsdtExchangeProvider.valueOf(rawProvider.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidProviderException("Неизвестный провайдер обмена: " + rawProvider.trim());
        }
    }

    static String providerLabel(UsdtExchangeProvider provider) {
        return switch (provider) {
            case BYBIT -> "Bybit";
            case FIXEDFLOAT -> "FixedFloat (ff.io)";
        };
    }
}
