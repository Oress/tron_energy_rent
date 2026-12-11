package org.ipan.nrgyrent.dashboard.auth;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.ipan.nrgyrent.domain.model.AppUser;
import org.ipan.nrgyrent.domain.model.DashboardSession;
import org.ipan.nrgyrent.domain.model.UserRole;
import org.ipan.nrgyrent.domain.model.repository.AppUserRepo;
import org.ipan.nrgyrent.domain.model.repository.DashboardSessionRepo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class DashboardAuthService {
    public static final String SESSION_COOKIE_NAME = "NRGYRENT_DASH_SESSION";

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String ALPHABET = UPPER + LOWER + DIGITS;
    private static final int GENERATED_PASSWORD_LENGTH = 16;
    private static final int TOKEN_BYTES = 32;
    private static final Duration LAST_SEEN_UPDATE_INTERVAL = Duration.ofMinutes(5);

    private final AppUserRepo appUserRepo;
    private final DashboardSessionRepo sessionRepo;
    private final PasswordEncoder passwordEncoder;
    private final String dummyHash;
    private final SecureRandom secureRandom = new SecureRandom();
    private final int sessionTtlDays;
    private final Map<String, Bucket> rateLimitBuckets = new ConcurrentHashMap<>();

    public DashboardAuthService(
            AppUserRepo appUserRepo,
            DashboardSessionRepo sessionRepo,
            @Value("${app.dashboard.session-ttl-days:14}") int sessionTtlDays
    ) {
        this.appUserRepo = appUserRepo;
        this.sessionRepo = sessionRepo;
        this.passwordEncoder = new BCryptPasswordEncoder(12);
        this.dummyHash = this.passwordEncoder.encode("nrgyrent-dummy-password-placeholder");
        this.sessionTtlDays = Math.max(1, sessionTtlDays);
    }

    public record PasswordResetResult(
            String plaintextPassword,
            Long telegramId,
            String username,
            Instant updatedAt
    ) {
    }

    public record AdminAccessStatus(
            Long telegramId,
            String username,
            boolean passwordConfigured,
            Instant passwordUpdatedAt
    ) {
    }

    public record LoginResult(
            String rawToken,
            DashboardAdminPrincipal principal,
            Duration ttl
    ) {
    }

    public static class InvalidCredentialsException extends RuntimeException {
        public InvalidCredentialsException() {
            super("Invalid credentials");
        }
    }

    public static class RateLimitExceededException extends RuntimeException {
        public RateLimitExceededException() {
            super("Too many login attempts");
        }
    }

    @Transactional(readOnly = true)
    public Optional<AdminAccessStatus> getAdminAccessStatus(Long telegramId) {
        return appUserRepo.findById(telegramId)
                .filter(this::isActiveAdmin)
                .map(user -> new AdminAccessStatus(
                        user.getTelegramId(),
                        user.getTelegramUsername(),
                        user.getDashboardPasswordHash() != null && !user.getDashboardPasswordHash().isBlank(),
                        user.getDashboardPasswordUpdatedAt()
                ));
    }

    @Transactional
    public PasswordResetResult resetPasswordForAdmin(Long telegramId) {
        AppUser user = appUserRepo.findById(telegramId)
                .filter(this::isActiveAdmin)
                .orElseThrow(() -> new IllegalStateException("Active admin user not found: " + telegramId));

        String plaintextPassword = generateSecurePassword();
        Instant now = Instant.now();

        user.setDashboardPasswordHash(passwordEncoder.encode(plaintextPassword));
        user.setDashboardPasswordUpdatedAt(now);
        appUserRepo.save(user);

        sessionRepo.deleteAllByUserTelegramId(telegramId);
        logger.info("Dashboard password reset for admin telegramId={} username={}", telegramId, user.getTelegramUsername());

        return new PasswordResetResult(plaintextPassword, user.getTelegramId(), user.getTelegramUsername(), now);
    }

    @Transactional
    public LoginResult login(String rawIdentifier, String rawPassword, String userAgent, String ipAddress) {
        String normalizedIdentifier = normalizeIdentifier(rawIdentifier);
        String safeIp = (ipAddress == null || ipAddress.isBlank()) ? "unknown" : ipAddress.trim();
        String ipKey = "ip:" + safeIp;
        String ipIdKey = "ip_id:" + safeIp + ":" + (normalizedIdentifier.isEmpty() ? "empty" : normalizedIdentifier.toLowerCase());

        if (!consumeLoginAttempt(ipKey, 20) || !consumeLoginAttempt(ipIdKey, 10)) {
            logger.warn("Dashboard login rate limit exceeded for ip={} identifier={}", ipAddress, normalizedIdentifier);
            throw new RateLimitExceededException();
        }

        if (normalizedIdentifier.isEmpty() || rawPassword == null || rawPassword.isEmpty()) {
            passwordEncoder.matches("dummy", dummyHash);
            throw new InvalidCredentialsException();
        }

        Optional<AppUser> userOpt = findUserByIdentifier(normalizedIdentifier);
        if (userOpt.isEmpty() || !isActiveAdmin(userOpt.get()) || userOpt.get().getDashboardPasswordHash() == null) {
            passwordEncoder.matches(rawPassword, dummyHash);
            throw new InvalidCredentialsException();
        }

        AppUser user = userOpt.get();
        if (!passwordEncoder.matches(rawPassword, user.getDashboardPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        byte[] tokenBytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(tokenBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        String tokenHash = hashToken(rawToken);

        Instant now = Instant.now();
        Duration ttl = Duration.ofDays(sessionTtlDays);
        Instant expiresAt = now.plus(ttl);

        DashboardSession session = new DashboardSession();
        session.setTokenHash(tokenHash);
        session.setUser(user);
        session.setCreatedAt(now);
        session.setExpiresAt(expiresAt);
        session.setLastSeenAt(now);
        session.setUserAgent(truncate(userAgent, 512));
        session.setIpAddress(truncate(ipAddress, 128));
        sessionRepo.save(session);

        DashboardAdminPrincipal principal = new DashboardAdminPrincipal(
                user.getTelegramId(),
                user.getTelegramUsername(),
                user.getTelegramFirstName(),
                expiresAt
        );
        logger.info("Admin logged into dashboard telegramId={} username={}", user.getTelegramId(), user.getTelegramUsername());
        return new LoginResult(rawToken, principal, ttl);
    }

    @Transactional
    public Optional<DashboardAdminPrincipal> authenticateToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }

        String tokenHash = hashToken(rawToken);
        Optional<DashboardSession> sessionOpt = sessionRepo.findWithUserByTokenHash(tokenHash);
        if (sessionOpt.isEmpty()) {
            return Optional.empty();
        }

        DashboardSession session = sessionOpt.get();
        Instant now = Instant.now();
        AppUser user = session.getUser();

        boolean expired = session.getExpiresAt() == null || !session.getExpiresAt().isAfter(now);
        boolean revokedByPasswordReset = user.getDashboardPasswordHash() == null
                || (user.getDashboardPasswordUpdatedAt() != null
                && session.getCreatedAt().isBefore(user.getDashboardPasswordUpdatedAt()));

        if (expired || !isActiveAdmin(user) || revokedByPasswordReset) {
            sessionRepo.delete(session);
            return Optional.empty();
        }

        if (session.getLastSeenAt() == null || session.getLastSeenAt().plus(LAST_SEEN_UPDATE_INTERVAL).isBefore(now)) {
            session.setLastSeenAt(now);
            sessionRepo.save(session);
        }

        return Optional.of(new DashboardAdminPrincipal(
                user.getTelegramId(),
                user.getTelegramUsername(),
                user.getTelegramFirstName(),
                session.getExpiresAt()
        ));
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        sessionRepo.deleteById(hashToken(rawToken));
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void cleanupExpiredSessions() {
        int removed = sessionRepo.deleteExpired(Instant.now());
        if (removed > 0) {
            logger.info("Cleaned up {} expired dashboard sessions", removed);
        }
    }

    private Optional<AppUser> findUserByIdentifier(String normalizedIdentifier) {
        if (normalizedIdentifier.matches("^\\d+$")) {
            try {
                Long telegramId = Long.parseLong(normalizedIdentifier);
                Optional<AppUser> byId = appUserRepo.findById(telegramId);
                if (byId.isPresent()) {
                    return byId;
                }
            } catch (NumberFormatException ignored) {
                // fall through to username lookup
            }
        }
        return appUserRepo.findByTelegramUsernameIgnoreCase(normalizedIdentifier);
    }

    private boolean isActiveAdmin(AppUser user) {
        return user != null
                && UserRole.ADMIN.equals(user.getRole())
                && !Boolean.TRUE.equals(user.getDisabled());
    }

    private String normalizeIdentifier(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        while (trimmed.startsWith("@")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed;
    }

    private String generateSecurePassword() {
        char[] chars = new char[GENERATED_PASSWORD_LENGTH];
        chars[0] = UPPER.charAt(secureRandom.nextInt(UPPER.length()));
        chars[1] = LOWER.charAt(secureRandom.nextInt(LOWER.length()));
        chars[2] = DIGITS.charAt(secureRandom.nextInt(DIGITS.length()));
        for (int i = 3; i < GENERATED_PASSWORD_LENGTH; i++) {
            chars[i] = ALPHABET.charAt(secureRandom.nextInt(ALPHABET.length()));
        }
        // Fisher-Yates shuffle
        for (int i = chars.length - 1; i > 0; i--) {
            int j = secureRandom.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }

    static String hashToken(String rawToken) {
        return DigestUtils.sha256Hex(rawToken);
    }

    private boolean consumeLoginAttempt(String key, long capacity) {
        if (rateLimitBuckets.size() > 10_000) {
            rateLimitBuckets.clear();
        }
        Bucket bucket = rateLimitBuckets.computeIfAbsent(key, k -> Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillGreedy(capacity, Duration.ofMinutes(5))
                        .build())
                .build());
        return bucket.tryConsume(1);
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
