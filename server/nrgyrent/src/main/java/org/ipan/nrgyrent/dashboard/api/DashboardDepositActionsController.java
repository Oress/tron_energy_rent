package org.ipan.nrgyrent.dashboard.api;

import lombok.RequiredArgsConstructor;
import org.ipan.nrgyrent.cron.UsdtDepositRetryClaimService;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositRetryOptionsResponse;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.RetryDepositRequest;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.RetryDepositResponse;
import org.ipan.nrgyrent.dashboard.auth.DashboardAdminPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/dashboard/cashflow/deposits")
@RequiredArgsConstructor
public class DashboardDepositActionsController {
    private final DashboardDepositActionsService depositActionsService;

    @GetMapping("/retry-options")
    public DepositRetryOptionsResponse getRetryOptions() {
        return depositActionsService.getRetryOptions();
    }

    @PostMapping(value = "/{id}/retry", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> retryDeposit(
            @PathVariable("id") Long depositId,
            @RequestBody(required = false) RetryDepositRequest body,
            @AuthenticationPrincipal DashboardAdminPrincipal principal
    ) {
        try {
            String provider = body == null ? null : body.provider();
            RetryDepositResponse response = depositActionsService.retryDeposit(depositId, provider, principal);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        } catch (DashboardDepositActionsService.InvalidProviderException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "INVALID_PROVIDER", "message", e.getMessage()));
        } catch (UsdtDepositRetryClaimService.DepositNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "DEPOSIT_NOT_FOUND", "message", e.getMessage()));
        } catch (UsdtDepositRetryClaimService.DepositRetryRejectedException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getErrorCode(), "message", e.getMessage()));
        }
    }
}
