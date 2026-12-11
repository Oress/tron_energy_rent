package org.ipan.nrgyrent.telegram.handlers;

import org.ipan.nrgyrent.dashboard.auth.DashboardAuthService;
import org.ipan.nrgyrent.domain.model.UserRole;
import org.ipan.nrgyrent.telegram.States;
import org.ipan.nrgyrent.telegram.mapdb.UserStateInMem;
import org.ipan.nrgyrent.telegram.state.TelegramState;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.statetransitions.MatchState;
import org.ipan.nrgyrent.telegram.statetransitions.StateHandlerRegistry;
import org.ipan.nrgyrent.telegram.statetransitions.UpdateType;
import org.ipan.nrgyrent.telegram.views.AdminViews;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DashboardAccessAdminHandlerTest {
    private final DashboardAuthService authService = mock(DashboardAuthService.class);
    private final AdminViews views = mock(AdminViews.class);
    private final TelegramState state = mock(TelegramState.class);
    private final DashboardAccessAdminHandler handler =
            new DashboardAccessAdminHandler(authService, views, state, "https://ops.example.com/dashboard");
    private final UserState adminUser = UserStateInMem.builder().telegramId(42L).role(UserRole.ADMIN).build();

    @Test
    void opensDashboardAccessScreen() {
        var status = new DashboardAuthService.AdminAccessStatus(42L, "boss", false, null);
        when(authService.getAdminAccessStatus(42L)).thenReturn(Optional.of(status));

        handler.show(adminUser, new Update());

        verify(views).dashboardAccess(adminUser, status, "https://ops.example.com/dashboard");
        verify(state).updateUserState(eq(42L), argThat(s -> s.getState() == States.ADMIN_DASHBOARD_ACCESS));
    }

    @Test
    void firstTimePasswordCreationGeneratesImmediatelyAndShowsOnce() {
        var before = new DashboardAuthService.AdminAccessStatus(42L, "boss", false, null);
        var now = Instant.now();
        var after = new DashboardAuthService.AdminAccessStatus(42L, "boss", true, now);
        var resetResult = new DashboardAuthService.PasswordResetResult("AbCd1234EfGh5678", 42L, "boss", now);

        when(authService.getAdminAccessStatus(42L)).thenReturn(Optional.of(before), Optional.of(after));
        when(authService.resetPasswordForAdmin(42L)).thenReturn(resetResult);

        handler.requestReset(adminUser, new Update());

        verify(authService).resetPasswordForAdmin(42L);
        verify(views).sendDashboardOneTimePassword(adminUser, resetResult, "https://ops.example.com/dashboard");
        verify(views).dashboardAccess(adminUser, after, "https://ops.example.com/dashboard");
    }

    @Test
    void existingPasswordAsksForConfirmationFirst() {
        var existing = new DashboardAuthService.AdminAccessStatus(42L, "boss", true, Instant.now());
        when(authService.getAdminAccessStatus(42L)).thenReturn(Optional.of(existing));

        handler.requestReset(adminUser, new Update());

        verify(authService, never()).resetPasswordForAdmin(any());
        verify(views).dashboardResetConfirm(adminUser);
        verify(state).updateUserState(eq(42L), argThat(s -> s.getState() == States.ADMIN_DASHBOARD_RESET_CONFIRM));
    }

    @Test
    void confirmResetGeneratesPasswordAndShowsOnce() {
        var now = Instant.now();
        var after = new DashboardAuthService.AdminAccessStatus(42L, "boss", true, now);
        var resetResult = new DashboardAuthService.PasswordResetResult("ZyXw9876VuTs5432", 42L, "boss", now);

        when(authService.resetPasswordForAdmin(42L)).thenReturn(resetResult);
        when(authService.getAdminAccessStatus(42L)).thenReturn(Optional.of(after));

        handler.confirmReset(adminUser, new Update());

        verify(authService).resetPasswordForAdmin(42L);
        verify(views).sendDashboardOneTimePassword(adminUser, resetResult, "https://ops.example.com/dashboard");
        verify(views).dashboardAccess(adminUser, after, "https://ops.example.com/dashboard");
    }

    @Test
    void everyDashboardCallbackRejectsNonAdminsThroughRealDispatcher() {
        var registry = new StateHandlerRegistry();
        for (var method : DashboardAccessAdminHandler.class.getDeclaredMethods()) {
            var annotation = method.getAnnotation(MatchState.class);
            if (annotation == null) continue;
            registry.register(annotation, method, handler);
            Update update = new Update();
            CallbackQuery query = new CallbackQuery();
            query.setData(annotation.callbackData());
            update.setCallbackQuery(query);
            var matcher = registry.getHandlers(annotation.state(), UpdateType.CALLBACK_QUERY).stream()
                    .filter(m -> m.getMethod().equals(method)).findFirst().orElseThrow();
            for (UserRole role : UserRole.values()) {
                var requester = UserStateInMem.builder().role(role).build();
                assertEquals(role == UserRole.ADMIN, matcher.matches(requester, update));
            }
        }
    }
}
