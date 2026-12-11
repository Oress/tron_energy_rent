package org.ipan.nrgyrent.dashboard.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard/auth")
@RequiredArgsConstructor
public class DashboardAuthController {
    private final DashboardAuthService authService;

    public record LoginRequest(
            @NotBlank String identifier,
            @NotBlank String password
    ) {
    }

    public record AdminProfileResponse(
            Long telegramId,
            String username,
            String firstName,
            Instant sessionExpiresAt
    ) {
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        try {
            String ipAddress = resolveClientIp(request);
            String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
            DashboardAuthService.LoginResult result = authService.login(
                    body.identifier(),
                    body.password(),
                    userAgent,
                    ipAddress
            );

            ResponseCookie cookie = ResponseCookie.from(DashboardAuthService.SESSION_COOKIE_NAME, result.rawToken())
                    .httpOnly(true)
                    .secure(isSecureRequest(request))
                    .sameSite("Lax")
                    .path("/")
                    .maxAge(result.ttl())
                    .build();

            DashboardAdminPrincipal principal = result.principal();
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookie.toString())
                    .body(new AdminProfileResponse(
                            principal.telegramId(),
                            principal.username(),
                            principal.firstName(),
                            principal.sessionExpiresAt()
                    ));
        } catch (DashboardAuthService.RateLimitExceededException e) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "RATE_LIMITED", "message", "Слишком много попыток входа. Повторите позже."));
        } catch (DashboardAuthService.InvalidCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "INVALID_CREDENTIALS", "message", "Неверный логин или пароль"));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        DashboardSessionAuthFilter.extractSessionCookie(request).ifPresent(authService::logout);

        ResponseCookie clearCookie = ResponseCookie.from(DashboardAuthService.SESSION_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(isSecureRequest(request))
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();

        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie.toString())
                .build();
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(@AuthenticationPrincipal DashboardAdminPrincipal principal) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "UNAUTHORIZED"));
        }
        return ResponseEntity.ok(new AdminProfileResponse(
                principal.telegramId(),
                principal.username(),
                principal.firstName(),
                principal.sessionExpiresAt()
        ));
    }

    private boolean isSecureRequest(HttpServletRequest request) {
        if (request.isSecure()) {
            return true;
        }
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        return forwardedProto != null && forwardedProto.equalsIgnoreCase("https");
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
