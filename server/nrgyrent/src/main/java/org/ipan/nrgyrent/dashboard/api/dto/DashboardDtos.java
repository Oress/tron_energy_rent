package org.ipan.nrgyrent.dashboard.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class DashboardDtos {
    private DashboardDtos() {
    }

    public record PageResponse<T>(
            List<T> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static <T> PageResponse<T> of(List<T> items, int page, int size, long total) {
            int totalPages = size <= 0 ? 0 : (int) Math.ceil((double) total / (double) size);
            return new PageResponse<>(items, page, size, total, totalPages);
        }
    }

    public record FilterOptionDto(
            String value,
            String displayName,
            String firstName,
            String balanceType
    ) {
    }

    public record ProviderLiquidityDto(
            String key,
            String label,
            long balanceSun,
            boolean low,
            Instant updatedAt
    ) {
    }

    public record OverviewResponse(
            long ordersProfitSun,
            long amlProfitSun,
            long totalProfitSun,
            long netLiquiditySun,
            long providerFeeSun,
            long refPayoutsSun,
            long refProfitRemainderSun,
            long depositsPeriodSun,
            long depositsAllTimeSun,
            long userBalancesTotalSun,
            long pendingRefPayoutsSun,
            long lowLiquidityThresholdSun,
            List<ProviderLiquidityDto> providers
    ) {
    }

    public record OrderDto(
            Long id,
            Instant createdAt,
            String username,
            String firstName,
            String balanceType,
            String balanceLabel,
            Integer txAmount,
            Integer energyAmount,
            String energyProvider,
            String tariffLabel,
            long sunAmount,
            long refCommissionSun,
            long refProfitRemainderSun,
            long profitSun,
            long providerFeeSun,
            String orderStatus,
            String receiveAddress,
            String serial,
            String txId,
            String correlationId,
            Long messageToUpdate,
            long activationFeeSun,
            Long autodelegateSessionId,
            String depositAddress
    ) {
    }

    public record OrdersCountsDto(
            long all,
            long refunded,
            long activeAutoDelegation
    ) {
    }

    public record OrdersPageResponse(
            PageResponse<OrderDto> page,
            OrdersCountsDto counts
    ) {
    }

    public record AutoDelegationSessionDto(
            Long id,
            String userDisplay,
            String username,
            String firstName,
            String address,
            String energyProvider,
            String status,
            Instant createdAt
    ) {
    }

    public record DepositDto(
            Long id,
            Instant createdAt,
            String balanceType,
            String balanceLabel,
            String username,
            String firstName,
            long activationFeeSun,
            String status,
            String depositType,
            long amountSun,
            Long originalAmountSun,
            String exchangeProvider,
            String exchangeOrderId,
            Long exchangeSendAmountSun,
            BigDecimal usdtToTrxRate,
            String walletTo,
            String walletFrom,
            String exchangeDepositAddress,
            String exchangePayoutAddress,
            String txId,
            String exchangeUsdtTx,
            String exchangeTrxTx,
            boolean retryable,
            String retryBlockedReason
    ) {
    }

    public record DepositRetryProviderOptionDto(
            String id,
            String label,
            boolean configured,
            String unavailableReason
    ) {
    }

    public record DepositRetryOptionsResponse(
            String defaultProvider,
            List<DepositRetryProviderOptionDto> providers
    ) {
    }

    public record RetryDepositRequest(
            String provider
    ) {
    }

    public record RetryDepositResponse(
            DepositDto deposit,
            String previousProvider,
            String previousStatus,
            String targetProvider,
            String message
    ) {
    }

    public record WithdrawalDto(
            Long id,
            Instant createdAt,
            String username,
            String firstName,
            String balanceType,
            String balanceLabel,
            long sunAmount,
            long feeSunAmount,
            String status,
            String receiveAddress,
            String txId
    ) {
    }

    public record ManualAdjustmentDto(
            Long id,
            String balanceType,
            String loginOrGroup,
            long amountFromSun,
            long amountToSun,
            long deltaSun,
            String changedByUsername,
            Instant createdAt
    ) {
    }

    public record CashflowCountsDto(
            long deposits,
            long withdrawals,
            long manualAdjustments
    ) {
    }

    public record UserProfitDto(
            Long balanceId,
            Instant joinedAt,
            String balanceType,
            String loginOrGroup,
            String username,
            String firstName,
            long profitSun,
            long availableBalanceSun,
            long incomeSun,
            long providerFeeSun,
            long refCommissionSun,
            long manualChangesSun,
            String referrerUsername,
            String tariffLabel
    ) {
    }

    public record ReferralItemDto(
            Long balanceId,
            Long userId,
            String label
    ) {
    }

    public record ReferralTreeNodeDto(
            Long referrerId,
            String referrerUsername,
            String referrerFirstName,
            String programLabel,
            long pendingCommissionSun,
            long paidPeriodSun,
            long paidAllSun,
            List<ReferralItemDto> referrals
    ) {
    }

    public record ReferralPayoutDto(
            Long id,
            String username,
            String firstName,
            long amountSun,
            Instant createdAt
    ) {
    }

    public record UserWithoutReferralDto(
            Long telegramId,
            String username,
            String firstName,
            Long balanceId,
            Long groupBalanceId
    ) {
    }

    public record UsersCountsDto(
            long balances,
            long referrers,
            long referralsTotal,
            long payouts,
            long withoutReferral
    ) {
    }

    public record AmlCheckDto(
            Long id,
            Instant createdAt,
            String username,
            String firstName,
            String balanceType,
            String balanceLabel,
            String provider,
            String tariffLabel,
            String walletAddress,
            long paidSun,
            long profitSun,
            long feeSun,
            String status,
            String paymentStatus,
            String clientOrderId,
            Double riskScore,
            String riskLevel,
            Boolean sanctioned
    ) {
    }

    public record AmlChecksResponse(
            PageResponse<AmlCheckDto> page,
            long periodProfitSun,
            long totalChecks,
            long activeAutoAmlCount
    ) {
    }

    public record AutoAmlSessionDto(
            Long sessionId,
            String watchedAddress,
            BigDecimal thresholdUsdt,
            Long userTelegramId,
            String username,
            String firstName,
            String amlProvider,
            BigDecimal balanceTrx,
            Instant sessionCreatedAt,
            long amlChecksLast24h,
            Instant lastAmlCheckAt
    ) {
    }
}
