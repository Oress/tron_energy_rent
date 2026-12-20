package org.ipan.nrgyrent.dashboard.api;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardAnalyticsController {
    private final DashboardAnalyticsRepository analyticsRepository;
    private final DashboardOrdersExportService ordersExportService;

    @GetMapping("/filters/options")
    public List<FilterOptionDto> getFilterOptions(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "500") int limit
    ) {
        return analyticsRepository.getFilterOptions(q, limit);
    }

    @GetMapping("/overview")
    public OverviewResponse getOverview(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return analyticsRepository.getOverview(from, to);
    }

    @GetMapping("/orders")
    public OrdersPageResponse getOrders(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String balanceType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getOrders(from, to, loginOrGroup, firstName, provider, balanceType, status, q, page, size);
    }

    @GetMapping("/orders/export")
    public void exportOrders(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String balanceType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "UTC") String tz,
            HttpServletResponse response
    ) throws IOException {
        String filename = ordersExportService.buildFilename(from, to, status, tz);
        ordersExportService.writeOrdersXlsx(
                from, to, loginOrGroup, firstName, provider, balanceType, status, q, tz,
                () -> {
                    response.setContentType(DashboardOrdersExportService.XLSX_CONTENT_TYPE);
                    response.setHeader(
                            HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename(filename).build().toString()
                    );
                    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                    return response.getOutputStream();
                }
        );
    }

    @GetMapping("/orders/inspect")
    public List<OrderDto> inspectOrder(@RequestParam String q) {
        return analyticsRepository.inspectOrder(q);
    }

    @GetMapping("/autodelegation/sessions")
    public List<AutoDelegationSessionDto> getAutoDelegationSessions() {
        return analyticsRepository.getActiveAutoDelegationSessions();
    }

    @GetMapping("/cashflow/counts")
    public CashflowCountsDto getCashflowCounts(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String balanceType
    ) {
        return analyticsRepository.getCashflowCounts(from, to, loginOrGroup, firstName, balanceType);
    }

    @GetMapping("/cashflow/deposits")
    public PageResponse<DepositDto> getDeposits(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String balanceType,
            @RequestParam(required = false) String exchangeProvider,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getDeposits(from, to, loginOrGroup, firstName, balanceType, exchangeProvider, q, page, size);
    }

    @GetMapping("/cashflow/withdrawals")
    public PageResponse<WithdrawalDto> getWithdrawals(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String balanceType,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getWithdrawals(from, to, loginOrGroup, firstName, balanceType, q, page, size);
    }

    @GetMapping("/cashflow/manual-adjustments")
    public PageResponse<ManualAdjustmentDto> getManualAdjustments(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String balanceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getManualAdjustments(from, to, loginOrGroup, balanceType, page, size);
    }

    @GetMapping("/users/counts")
    public UsersCountsDto getUsersCounts(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return analyticsRepository.getUsersCounts(from, to);
    }

    @GetMapping("/users/profitability")
    public PageResponse<UserProfitDto> getUserProfitability(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String balanceType,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getUserProfitability(
                from, to, loginOrGroup, firstName, balanceType, q, sortBy, sortDir, page, size
        );
    }

    @GetMapping("/users/referrals")
    public List<ReferralTreeNodeDto> getReferralTree(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String q
    ) {
        return analyticsRepository.getReferralTree(from, to, q);
    }

    @GetMapping("/users/referral-payouts")
    public PageResponse<ReferralPayoutDto> getReferralPayouts(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getReferralPayouts(from, to, q, page, size);
    }

    @GetMapping("/users/without-referral")
    public List<UserWithoutReferralDto> getUsersWithoutReferral() {
        return analyticsRepository.getUsersWithoutReferral();
    }

    @GetMapping("/aml/checks")
    public AmlChecksResponse getAmlChecks(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) List<String> loginOrGroup,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String balanceType,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return analyticsRepository.getAmlChecks(from, to, loginOrGroup, firstName, provider, balanceType, q, page, size);
    }

    @GetMapping("/aml/auto-sessions")
    public List<AutoAmlSessionDto> getAutoAmlSessions() {
        return analyticsRepository.getActiveAutoAmlSessions();
    }
}
