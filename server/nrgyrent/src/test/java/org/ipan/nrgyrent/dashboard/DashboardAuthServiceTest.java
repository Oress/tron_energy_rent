package org.ipan.nrgyrent.dashboard;

import org.ipan.nrgyrent.dashboard.auth.DashboardAuthService;
import org.ipan.nrgyrent.domain.model.AppUser;
import org.ipan.nrgyrent.domain.model.DashboardSession;
import org.ipan.nrgyrent.domain.model.UserRole;
import org.ipan.nrgyrent.domain.model.repository.AppUserRepo;
import org.ipan.nrgyrent.domain.model.repository.DashboardSessionRepo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DashboardAuthServiceTest {
    private AppUserRepo appUserRepo;
    private DashboardSessionRepo sessionRepo;
    private DashboardAuthService authService;
    private Map<String, DashboardSession> storedSessions;
    private AppUser admin;

    @BeforeEach
    void setUp() {
        appUserRepo = mock(AppUserRepo.class);
        sessionRepo = mock(DashboardSessionRepo.class);
        storedSessions = new ConcurrentHashMap<>();

        when(sessionRepo.save(any(DashboardSession.class))).thenAnswer(inv -> {
            DashboardSession s = inv.getArgument(0);
            storedSessions.put(s.getTokenHash(), s);
            return s;
        });
        when(sessionRepo.findWithUserByTokenHash(anyString())).thenAnswer(inv ->
                Optional.ofNullable(storedSessions.get(inv.getArgument(0, String.class))));
        doAnswer(inv -> {
            Long uid = inv.getArgument(0, Long.class);
            storedSessions.values().removeIf(s -> s.getUser().getTelegramId().equals(uid));
            return null;
        }).when(sessionRepo).deleteAllByUserTelegramId(anyLong());
        doAnswer(inv -> {
            storedSessions.remove(inv.getArgument(0, String.class));
            return null;
        }).when(sessionRepo).deleteById(anyString());
        doAnswer(inv -> {
            DashboardSession s = inv.getArgument(0, DashboardSession.class);
            storedSessions.remove(s.getTokenHash());
            return null;
        }).when(sessionRepo).delete(any(DashboardSession.class));

        admin = new AppUser();
        admin.setTelegramId(777001L);
        admin.setTelegramUsername("OpsAdmin");
        admin.setTelegramFirstName("Ivan");
        admin.setRole(UserRole.ADMIN);
        admin.setDisabled(false);

        when(appUserRepo.findById(777001L)).thenReturn(Optional.of(admin));
        when(appUserRepo.findByTelegramUsernameIgnoreCase("opsadmin")).thenReturn(Optional.of(admin));
        when(appUserRepo.findByTelegramUsernameIgnoreCase("OpsAdmin")).thenReturn(Optional.of(admin));
        when(appUserRepo.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        authService = new DashboardAuthService(appUserRepo, sessionRepo, 14);
    }

    @Test
    void resetsPasswordAndAllowsLoginByUsernameOrTelegramId() {
        var reset = authService.resetPasswordForAdmin(777001L);
        assertEquals(16, reset.plaintextPassword().length());
        assertNotNull(admin.getDashboardPasswordHash());
        assertNotEquals(reset.plaintextPassword(), admin.getDashboardPasswordHash());

        var byUsername = authService.login("@opsadmin", reset.plaintextPassword(), "Chrome", "10.0.0.1");
        assertEquals(777001L, byUsername.principal().telegramId());
        assertTrue(authService.authenticateToken(byUsername.rawToken()).isPresent());

        var byId = authService.login("777001", reset.plaintextPassword(), "Safari", "10.0.0.2");
        assertEquals("OpsAdmin", byId.principal().username());
        assertTrue(authService.authenticateToken(byId.rawToken()).isPresent());
    }

    @Test
    void passwordResetRevokesExistingSessionsImmediately() {
        var first = authService.resetPasswordForAdmin(777001L);
        var login = authService.login("OpsAdmin", first.plaintextPassword(), "UA", "10.0.0.1");
        assertTrue(authService.authenticateToken(login.rawToken()).isPresent());

        var second = authService.resetPasswordForAdmin(777001L);
        assertNotEquals(first.plaintextPassword(), second.plaintextPassword());
        assertTrue(authService.authenticateToken(login.rawToken()).isEmpty());
        assertThrows(DashboardAuthService.InvalidCredentialsException.class,
                () -> authService.login("OpsAdmin", first.plaintextPassword(), "UA", "10.0.0.1"));
    }

    @Test
    void rejectsNonAdminsDisabledUsersAndDemotedSessions() {
        AppUser regularUser = new AppUser();
        regularUser.setTelegramId(999L);
        regularUser.setTelegramUsername("regular");
        regularUser.setRole(UserRole.USER);
        regularUser.setDisabled(false);
        when(appUserRepo.findById(999L)).thenReturn(Optional.of(regularUser));
        when(appUserRepo.findByTelegramUsernameIgnoreCase("regular")).thenReturn(Optional.of(regularUser));

        assertThrows(IllegalStateException.class, () -> authService.resetPasswordForAdmin(999L));
        assertThrows(DashboardAuthService.InvalidCredentialsException.class,
                () -> authService.login("regular", "anything", "UA", "10.0.0.1"));

        var reset = authService.resetPasswordForAdmin(777001L);
        var login = authService.login("777001", reset.plaintextPassword(), "UA", "10.0.0.1");
        assertTrue(authService.authenticateToken(login.rawToken()).isPresent());

        admin.setRole(UserRole.USER);
        assertTrue(authService.authenticateToken(login.rawToken()).isEmpty());

        admin.setRole(UserRole.ADMIN);
        admin.setDisabled(true);
        assertThrows(DashboardAuthService.InvalidCredentialsException.class,
                () -> authService.login("777001", reset.plaintextPassword(), "UA", "10.0.0.1"));
    }

    @Test
    void logoutRemovesSession() {
        var reset = authService.resetPasswordForAdmin(777001L);
        var login = authService.login("777001", reset.plaintextPassword(), "UA", "10.0.0.1");
        assertTrue(authService.authenticateToken(login.rawToken()).isPresent());

        authService.logout(login.rawToken());
        assertTrue(authService.authenticateToken(login.rawToken()).isEmpty());
    }

    @Test
    void expiredSessionIsRejected() {
        var reset = authService.resetPasswordForAdmin(777001L);
        var login = authService.login("777001", reset.plaintextPassword(), "UA", "10.0.0.1");
        ArgumentCaptor<DashboardSession> captor = ArgumentCaptor.forClass(DashboardSession.class);
        verify(sessionRepo).save(captor.capture());
        captor.getValue().setExpiresAt(Instant.now().minusSeconds(10));

        assertTrue(authService.authenticateToken(login.rawToken()).isEmpty());
    }
}
