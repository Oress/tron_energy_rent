package org.ipan.nrgyrent.telegram.handlers;

import lombok.extern.slf4j.Slf4j;
import org.ipan.nrgyrent.dashboard.auth.DashboardAuthService;
import org.ipan.nrgyrent.telegram.InlineMenuCallbacks;
import org.ipan.nrgyrent.telegram.States;
import org.ipan.nrgyrent.telegram.state.TelegramState;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.statetransitions.MatchState;
import org.ipan.nrgyrent.telegram.statetransitions.TransitionHandler;
import org.ipan.nrgyrent.telegram.views.AdminViews;
import org.springframework.beans.factory.annotation.Value;
import org.telegram.telegrambots.meta.api.objects.Update;

@TransitionHandler
@Slf4j
public class DashboardAccessAdminHandler {
    private final DashboardAuthService dashboardAuthService;
    private final AdminViews adminViews;
    private final TelegramState telegramState;
    private final String dashboardUrl;

    public DashboardAccessAdminHandler(
            DashboardAuthService dashboardAuthService,
            AdminViews adminViews,
            TelegramState telegramState,
            @Value("${app.dashboard.url:}") String dashboardUrl
    ) {
        this.dashboardAuthService = dashboardAuthService;
        this.adminViews = adminViews;
        this.telegramState = telegramState;
        this.dashboardUrl = dashboardUrl;
    }

    @MatchState(forAdmin = true, state = States.ADMIN_MENU, callbackData = InlineMenuCallbacks.MANAGE_DASHBOARD)
    public void show(UserState userState, Update update) {
        dashboardAuthService.getAdminAccessStatus(userState.getTelegramId()).ifPresent(status -> {
            adminViews.dashboardAccess(userState, status, dashboardUrl);
            telegramState.updateUserState(userState.getTelegramId(), userState.withState(States.ADMIN_DASHBOARD_ACCESS));
        });
    }

    @MatchState(forAdmin = true, state = States.ADMIN_DASHBOARD_ACCESS, callbackData = InlineMenuCallbacks.ADMIN_DASHBOARD_RESET_PASSWORD)
    public void requestReset(UserState userState, Update update) {
        dashboardAuthService.getAdminAccessStatus(userState.getTelegramId()).ifPresent(status -> {
            if (status.passwordConfigured()) {
                adminViews.dashboardResetConfirm(userState);
                telegramState.updateUserState(
                        userState.getTelegramId(),
                        userState.withState(States.ADMIN_DASHBOARD_RESET_CONFIRM)
                );
            } else {
                performResetAndShowOnce(userState);
            }
        });
    }

    @MatchState(forAdmin = true, state = States.ADMIN_DASHBOARD_RESET_CONFIRM, callbackData = InlineMenuCallbacks.ADMIN_DASHBOARD_RESET_CONFIRM)
    public void confirmReset(UserState userState, Update update) {
        performResetAndShowOnce(userState);
    }

    @MatchState(forAdmin = true, state = States.ADMIN_DASHBOARD_RESET_CONFIRM, callbackData = InlineMenuCallbacks.ADMIN_DASHBOARD_RESET_CANCEL)
    public void cancelReset(UserState userState, Update update) {
        show(userState, update);
    }

    private void performResetAndShowOnce(UserState userState) {
        DashboardAuthService.PasswordResetResult result =
                dashboardAuthService.resetPasswordForAdmin(userState.getTelegramId());
        dashboardAuthService.getAdminAccessStatus(userState.getTelegramId()).ifPresent(status -> {
            adminViews.dashboardAccess(userState, status, dashboardUrl);
            telegramState.updateUserState(userState.getTelegramId(), userState.withState(States.ADMIN_DASHBOARD_ACCESS));
        });
        adminViews.sendDashboardOneTimePassword(userState, result, dashboardUrl);
    }
}
