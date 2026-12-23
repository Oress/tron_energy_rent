package org.ipan.nrgyrent.dashboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import jakarta.servlet.http.Cookie;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.ipan.nrgyrent.cron.UsdtDepositRetryClaimService;
import org.ipan.nrgyrent.dashboard.api.DashboardAnalyticsController;
import org.ipan.nrgyrent.dashboard.api.DashboardAnalyticsRepository;
import org.ipan.nrgyrent.dashboard.api.DashboardDepositActionsController;
import org.ipan.nrgyrent.dashboard.api.DashboardDepositActionsService;
import org.ipan.nrgyrent.dashboard.api.DashboardOrdersExportService;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositDto;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositRetryOptionsResponse;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositRetryProviderOptionDto;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.OverviewResponse;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.RetryDepositResponse;
import org.ipan.nrgyrent.dashboard.auth.DashboardAdminPrincipal;
import org.ipan.nrgyrent.dashboard.auth.DashboardAuthController;
import org.ipan.nrgyrent.dashboard.auth.DashboardAuthService;
import org.ipan.nrgyrent.dashboard.auth.DashboardSecurityConfig;
import org.ipan.nrgyrent.dashboard.web.DashboardSpaController;
import org.ipan.nrgyrent.dashboard.web.DashboardWebMvcConfig;
import org.ipan.nrgyrent.domain.model.EnergyProviderName;
import org.ipan.nrgyrent.itrx.ItrxService;
import org.ipan.nrgyrent.itrx.controller.ItrxCallbackController;
import org.ipan.nrgyrent.itrx.controller.TrxxCallbackController;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        DashboardAuthController.class,
        DashboardAnalyticsController.class,
        DashboardDepositActionsController.class,
        DashboardSpaController.class,
        ItrxCallbackController.class,
        TrxxCallbackController.class
})
@Import({DashboardSecurityConfig.class, DashboardWebMvcConfig.class, DashboardOrdersExportService.class})
@TestPropertySource(properties = {
        "app.itrx.key=test-itrx-key",
        "app.itrx.secret=test-itrx-secret",
        "app.trxx.key=test-trxx-key",
        "app.trxx.secret=test-trxx-secret"
})
class DashboardSecurityAndCallbacksTest {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardAuthService authService;

    @MockitoBean
    private DashboardAnalyticsRepository analyticsRepository;

    @MockitoBean
    private DashboardDepositActionsService depositActionsService;

    @MockitoBean
    private ItrxService itrxService;

    @Test
    void itrxCallbackPassesWithoutAuthOrCsrfAndValidatesHmac() throws Exception {
        TreeMap<String, Object> body = new TreeMap<>(Map.of("serial", "abc123", "status", 40));
        String json = GSON.toJson(body);
        String ts = "1700000000";
        String sig = new HmacUtils(HmacAlgorithms.HMAC_SHA_256, "test-itrx-secret").hmacHex(ts + "&" + json);

        mockMvc.perform(post("/api/itrx/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("TIMESTAMP", ts)
                        .header("SIGNATURE", sig)
                        .content(json))
                .andExpect(status().isOk());

        verify(itrxService).processCallback(any(), eq(EnergyProviderName.ITRX));

        mockMvc.perform(post("/api/itrx/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("TIMESTAMP", ts)
                        .header("SIGNATURE", "bad-signature")
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string("Invalid signature"));
    }

    @Test
    void trxxCallbackPassesWithoutAuthOrCsrfAndValidatesHmac() throws Exception {
        TreeMap<String, Object> body = new TreeMap<>(Map.of("serial", "trxx999", "status", 40));
        String json = GSON.toJson(body);
        String ts = "1700000001";
        String sig = new HmacUtils(HmacAlgorithms.HMAC_SHA_256, "test-trxx-secret").hmacHex(ts + "&" + json);

        mockMvc.perform(post("/api/trxx/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("TIMESTAMP", ts)
                        .header("SIGNATURE", sig)
                        .content(json))
                .andExpect(status().isOk());

        verify(itrxService).processCallback(any(), eq(EnergyProviderName.TRXX));
    }

    @Test
    void dashboardApiRejectsUnauthenticatedAndAllowsAuthenticatedAdmin() throws Exception {
        mockMvc.perform(get("/api/dashboard/overview"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/dashboard/auth/me"))
                .andExpect(status().isUnauthorized());

        DashboardAdminPrincipal principal = new DashboardAdminPrincipal(
                1001L, "ops_admin", "Ops", Instant.now().plusSeconds(3600));
        when(authService.authenticateToken("valid-token")).thenReturn(Optional.of(principal));
        when(analyticsRepository.getOverview(any(), any())).thenReturn(new OverviewResponse(
                100L, 50L, 150L, 500L, 10L, 5L, 2L, 1000L, 2000L, 300L, 20L, 800_000_000L,
                List.of()
        ));

        mockMvc.perform(get("/api/dashboard/overview")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProfitSun").value(150));

        mockMvc.perform(get("/api/dashboard/auth/me")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ops_admin"));
    }

    @Test
    void ordersExportRequiresAdminAndStreamsValidXlsx() throws Exception {
        mockMvc.perform(get("/api/dashboard/orders/export"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));

        DashboardAdminPrincipal principal = new DashboardAdminPrincipal(
                1001L, "ops_admin", "Ops", Instant.now().plusSeconds(3600));
        when(authService.authenticateToken("valid-token")).thenReturn(Optional.of(principal));

        var mvcResult = mockMvc.perform(get("/api/dashboard/orders/export")
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-31T23:59:59Z")
                        .param("status", "REFUNDED")
                        .param("tz", "UTC")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString(DashboardOrdersExportService.XLSX_CONTENT_TYPE)))
                .andExpect(header().string("Content-Disposition", containsString("orders_refunded_2026-12-01_2026-12-31.xlsx")))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();

        byte[] xlsxBytes = mvcResult.getResponse().getContentAsByteArray();
        assertTrue(xlsxBytes.length > 100);
        assertEquals('P', xlsxBytes[0]);
        assertEquals('K', xlsxBytes[1]);
        verify(analyticsRepository).streamOrdersForExport(
                eq(Instant.parse("2026-12-01T00:00:00Z")),
                eq(Instant.parse("2026-12-31T23:59:59Z")),
                isNull(),
                isNull(),
                isNull(),
                isNull(),
                eq("REFUNDED"),
                isNull(),
                any()
        );
    }

    @Test
    void loginSetsHttpOnlyCookie() throws Exception {
        DashboardAdminPrincipal principal = new DashboardAdminPrincipal(
                1001L, "ops_admin", "Ops", Instant.now().plusSeconds(3600));
        when(authService.login(eq("ops_admin"), eq("secret123"), any(), any()))
                .thenReturn(new DashboardAuthService.LoginResult("raw-session-token", principal, Duration.ofDays(14)));

        mockMvc.perform(post("/api/dashboard/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"ops_admin\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("NRGYRENT_DASH_SESSION=raw-session-token")))
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
                .andExpect(header().string("Set-Cookie", containsString("SameSite=Lax")))
                .andExpect(jsonPath("$.telegramId").value(1001));
    }

    @Test
    void spaRoutesRedirectRootAndForwardDeepLinks() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard/"));

        mockMvc.perform(get("/dashboard/orders"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/dashboard/index.html"))
                .andExpect(header().string("Cache-Control", containsString("no-cache")));

        mockMvc.perform(get("/dashboard/orders/inspect/3bfa8a51c24405cc657eca3a2d8ed30d"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/dashboard/index.html"));
    }

    @Test
    void packagedStaticDashboardAssetsAreServedWhenFrontendBuilt() throws Exception {
        Assumptions.assumeTrue(
                new ClassPathResource("static/dashboard/index.html").exists(),
                "Skipping static SPA asset check when frontend build is skipped"
        );

        mockMvc.perform(get("/dashboard/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-cache")))
                .andExpect(content().string(containsString("<base href=\"/dashboard/\">")));

        mockMvc.perform(get("/dashboard/favicon.ico"))
                .andExpect(status().isOk());
    }

    @Test
    void logoutClearsSessionCookieAndBlankLoginReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/dashboard/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/dashboard/auth/logout")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "old-token")))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));

        verify(authService).logout("old-token");
    }

    @Test
    void depositRetryEndpointsRequireAdminAndReturnProperStatuses() throws Exception {
        mockMvc.perform(get("/api/dashboard/cashflow/deposits/retry-options"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/dashboard/cashflow/deposits/42/retry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"BYBIT\"}"))
                .andExpect(status().isUnauthorized());

        DashboardAdminPrincipal principal = new DashboardAdminPrincipal(
                1001L, "ops_admin", "Ops", Instant.now().plusSeconds(3600));
        when(authService.authenticateToken("valid-token")).thenReturn(Optional.of(principal));

        when(depositActionsService.getRetryOptions()).thenReturn(new DepositRetryOptionsResponse(
                "FIXEDFLOAT",
                List.of(
                        new DepositRetryProviderOptionDto("BYBIT", "Bybit", true, null),
                        new DepositRetryProviderOptionDto("FIXEDFLOAT", "FixedFloat (ff.io)", true, null)
                )
        ));

        mockMvc.perform(get("/api/dashboard/cashflow/deposits/retry-options")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultProvider").value("FIXEDFLOAT"))
                .andExpect(jsonPath("$.providers[0].id").value("BYBIT"))
                .andExpect(jsonPath("$.providers[1].id").value("FIXEDFLOAT"));

        DepositDto updatedDto = new DepositDto(
                42L, Instant.parse("2026-12-23T10:00:00Z"), "INDIVIDUAL", null, "alice", "Alice",
                0L, "USDT_EXCHANGE_PREPARING", "USDT", 0L, 50_000_000L, "BYBIT", null, null, null,
                "TTO", "TFROM", null, null, "deptx", null, null, false, null
        );
        when(depositActionsService.retryDeposit(eq(42L), eq("BYBIT"), eq(principal))).thenReturn(
                new RetryDepositResponse(updatedDto, "FIXEDFLOAT", "USDT_EXCHANGE_PREPARATION_FAILED", "BYBIT",
                        "Депозит #42 перезапущен через Bybit")
        );

        mockMvc.perform(post("/api/dashboard/cashflow/deposits/42/retry")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"BYBIT\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.targetProvider").value("BYBIT"))
                .andExpect(jsonPath("$.deposit.status").value("USDT_EXCHANGE_PREPARING"))
                .andExpect(jsonPath("$.deposit.retryable").value(false));

        when(depositActionsService.retryDeposit(eq(42L), eq("UNKNOWN"), eq(principal)))
                .thenThrow(new DashboardDepositActionsService.InvalidProviderException("Неизвестный провайдер обмена: UNKNOWN"));
        mockMvc.perform(post("/api/dashboard/cashflow/deposits/42/retry")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_PROVIDER"));

        when(depositActionsService.retryDeposit(eq(999L), eq("BYBIT"), eq(principal)))
                .thenThrow(new UsdtDepositRetryClaimService.DepositNotFoundException(999L));
        mockMvc.perform(post("/api/dashboard/cashflow/deposits/999/retry")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"BYBIT\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("DEPOSIT_NOT_FOUND"));

        when(depositActionsService.retryDeposit(eq(43L), eq("BYBIT"), eq(principal)))
                .thenThrow(new UsdtDepositRetryClaimService.DepositRetryRejectedException("FUNDS_ALREADY_SENT", "USDT уже отправлены"));
        mockMvc.perform(post("/api/dashboard/cashflow/deposits/43/retry")
                        .cookie(new Cookie(DashboardAuthService.SESSION_COOKIE_NAME, "valid-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"BYBIT\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("FUNDS_ALREADY_SENT"));
    }
}
