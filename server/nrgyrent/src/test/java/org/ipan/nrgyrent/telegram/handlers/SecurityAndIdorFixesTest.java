package org.ipan.nrgyrent.telegram.handlers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.ipan.nrgyrent.application.service.AmlCheckSubmitter;
import org.ipan.nrgyrent.application.service.AutoAmlService;
import org.ipan.nrgyrent.application.service.EnergyService;
import org.ipan.nrgyrent.domain.model.*;
import org.ipan.nrgyrent.domain.model.autoaml.AutoAmlSessionDeactivationReason;
import org.ipan.nrgyrent.domain.model.repository.*;
import org.ipan.nrgyrent.domain.service.BalanceService;
import org.ipan.nrgyrent.domain.service.UserService;
import org.ipan.nrgyrent.domain.service.UserWalletService;
import org.ipan.nrgyrent.itrx.ItrxService;
import org.ipan.nrgyrent.itrx.controller.ItrxCallbackController;
import org.ipan.nrgyrent.itrx.controller.TrxxCallbackController;
import org.ipan.nrgyrent.netts.AmlPriceCache;
import org.ipan.nrgyrent.telegram.InlineMenuCallbacks;
import org.ipan.nrgyrent.telegram.States;
import org.ipan.nrgyrent.telegram.TelegramMessages;
import org.ipan.nrgyrent.telegram.mapdb.TelegramStateInMem;
import org.ipan.nrgyrent.telegram.mapdb.UserStateInMem;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.statetransitions.MatchState;
import org.ipan.nrgyrent.telegram.statetransitions.StateHandlerRegistry;
import org.ipan.nrgyrent.telegram.statetransitions.UpdateType;
import org.ipan.nrgyrent.telegram.utils.ParseUtils;
import org.ipan.nrgyrent.telegram.views.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapdb.DB;
import org.mapdb.DBMaker;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.UserShared;
import org.telegram.telegrambots.meta.api.objects.UsersShared;
import org.telegram.telegrambots.meta.api.objects.message.Message;

class SecurityAndIdorFixesTest {
    private static final long ATTACKER_ID = 100L;
    private static final long VICTIM_ID = 200L;
    private static final String VALID_ADDRESS = "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk";

    private DB db;
    private TelegramStateInMem state;

    @BeforeEach
    void setUp() {
        db = DBMaker.memoryDB().make();
        state = new TelegramStateInMem(db, Jackson2ObjectMapperBuilder.json().build());
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void walletPreviewBlocksOtherUsersAndHandlesMissingOrMalformedIds() {
        UserWalletService walletService = mock(UserWalletService.class);
        UserWalletRepo walletRepo = mock(UserWalletRepo.class);
        WalletsViews walletsViews = mock(WalletsViews.class);
        UserWalletsHandler handler = new UserWalletsHandler(state, walletService, walletRepo, walletsViews);

        AppUser victim = new AppUser();
        victim.setTelegramId(VICTIM_ID);
        UserWallet victimWallet = new UserWallet();
        victimWallet.setId(55L);
        victimWallet.setUser(victim);
        victimWallet.setAddress(VALID_ADDRESS);
        victimWallet.setLabel("Victim Wallet");
        when(walletRepo.findById(55L)).thenReturn(Optional.of(victimWallet));
        when(walletRepo.findById(999L)).thenReturn(Optional.empty());

        UserState attacker = userState(ATTACKER_ID, States.WALLETS, UserRole.USER);
        handler.handleOpenWallet(attacker, callback("/wallet/55"));
        handler.handleOpenWallet(attacker, callback("/wallet/999"));
        handler.handleOpenWallet(attacker, callback("/wallet/not-a-number"));

        verifyNoInteractions(walletsViews);
        assertEquals(States.WALLETS, state.getOrCreateUserState(ATTACKER_ID).getState());
    }

    @Test
    void amlHistoryBlocksOtherBalancesReportsAndMalformedIds() {
        UserService userService = mock(UserService.class);
        AmlVerificationRepo repo = mock(AmlVerificationRepo.class);
        AmlViews views = mock(AmlViews.class);
        AmlHandler handler = new AmlHandler(
                state, userService, repo, mock(AmlPriceCache.class),
                mock(AmlCheckSubmitter.class), views, mock(TelegramMessages.class), mock(UserWalletService.class));

        Balance attackerBalance = new Balance();
        attackerBalance.setId(10L);
        AppUser attackerUser = new AppUser();
        attackerUser.setTelegramId(ATTACKER_ID);
        attackerUser.setBalance(attackerBalance);
        when(userService.getById(ATTACKER_ID)).thenReturn(attackerUser);

        Balance victimBalance = new Balance();
        victimBalance.setId(20L);
        AmlVerification victimReport = new AmlVerification();
        victimReport.setId(77L);
        victimReport.setBalance(victimBalance);
        when(repo.findById(77L)).thenReturn(Optional.of(victimReport));

        UserState attacker = userState(ATTACKER_ID, States.AML_HISTORY, UserRole.USER);
        handler.showHistoryItem(attacker, callback("/aml_view/77"));
        handler.showHistoryItem(attacker, callback("/aml_view/abc"));

        verifyNoInteractions(views);
        assertEquals(States.AML_HISTORY, state.getOrCreateUserState(ATTACKER_ID).getState());
    }

    @Test
    void autoAmlDeactivationEnforcesOwnershipAndCatchesInvalidThreshold() {
        AutoAmlViews views = mock(AutoAmlViews.class);
        AutoAmlSessionRepo repo = mock(AutoAmlSessionRepo.class);
        AutoAmlService autoAmlService = mock(AutoAmlService.class);
        AutoAmlHandler handler = new AutoAmlHandler(
                views, mock(TelegramMessages.class), state, repo, autoAmlService,
                mock(UserService.class), new ParseUtils(), mock(UserWalletService.class));

        when(autoAmlService.deactivateSessionForUser(88L, ATTACKER_ID, AutoAmlSessionDeactivationReason.MANUAL))
                .thenThrow(new IllegalArgumentException("Active auto-AML session not found for user: 88"));
        when(repo.findActiveSessionsWithWalletInfo(ATTACKER_ID)).thenReturn(List.of());

        UserState attacker = userState(ATTACKER_ID, States.AUTO_AML_MENU, UserRole.USER);
        handler.toggleAutoAmlSession(attacker, callback(InlineMenuCallbacks.createToggleAutoAmlCallback(null, 88L)));

        verify(autoAmlService).deactivateSessionForUser(88L, ATTACKER_ID, AutoAmlSessionDeactivationReason.MANUAL);
        verify(views, never()).showSessionStopped(any(), any());
        verify(views).showAutoAmlMenu(attacker, List.of());

        // Reject invalid TRON address in callback
        handler.toggleAutoAmlSession(attacker, callback(InlineMenuCallbacks.createToggleAutoAmlCallback("Thanks", null)));
        verify(views, never()).showThresholdPrompt(any());

        // Catch IllegalArgumentException from ParseUtils on non-numeric threshold
        UserState promptState = userState(ATTACKER_ID, States.AUTO_AML_THRESHOLD_PROMPT, UserRole.USER);
        handler.handleThresholdInput(promptState, textMessage("not-a-number"));
        verify(views).showInvalidThreshold(promptState);
    }

    @Test
    void autoDelegationDeactivationEnforcesOwnershipAndRejectsInvalidAddress() {
        AutoDelegationViews views = mock(AutoDelegationViews.class);
        AutoDelegationSessionRepo repo = mock(AutoDelegationSessionRepo.class);
        EnergyService energyService = mock(EnergyService.class);
        AutoDelegationHandler handler = new AutoDelegationHandler(
                views, mock(TelegramMessages.class), state, repo, energyService,
                mock(UserService.class), mock(UserWalletService.class));

        when(energyService.deactivateSessionManually(99L, ATTACKER_ID))
                .thenThrow(new IllegalArgumentException("Active session not found for user"));
        when(repo.findActiveSessionsWithWalletInfo(ATTACKER_ID)).thenReturn(List.of());

        UserState attacker = userState(ATTACKER_ID, States.AUTOTOPUP, UserRole.USER);
        handler.toggleAutoTopupSession(attacker, callback(InlineMenuCallbacks.createToggleAutoTopupCallback(null, 99L)));

        verify(energyService).deactivateSessionManually(99L, ATTACKER_ID);
        verify(views, never()).autoDelegateSessionStoppedManually(any(), any());
        verify(views).autoDelegationMenu(attacker, List.of());

        handler.toggleAutoTopupSession(attacker, callback(InlineMenuCallbacks.createToggleAutoTopupCallback("Thanks", null)));
        verifyNoMoreInteractions(energyService);
    }

    @Test
    void managerCheckRejectsManagerlessAndInactiveGroupAndDemotedManager() {
        BalanceRepo balanceRepo = mock(BalanceRepo.class);
        ManageGroupActionsView view = mock(ManageGroupActionsView.class);
        ManageGroupSearchHandler searchHandler = new ManageGroupSearchHandler(
                10, state, mock(TelegramMessages.class), balanceRepo, view);

        Balance managerless = new Balance();
        managerless.setId(5L);
        managerless.setIsActive(true);
        managerless.setManager(null);
        when(balanceRepo.findById(5L)).thenReturn(Optional.of(managerless));

        UserState caller = userState(ATTACKER_ID, States.MAIN_MENU, UserRole.USER);
        searchHandler.openGroupBalanceForManager(caller, 5L);

        verify(view).userNotManager(caller);
        verify(view, never()).updMenuToManageGroupActionsMenuForManager(any(), any());

        // Demoted manager submitting UsersShared in MANAGER_GROUPS_ACTION_ADD_USERS is blocked
        UserService userService = mock(UserService.class);
        BalanceService balanceService = mock(BalanceService.class);
        ManagerGroupPreviewHandler managerHandler = new ManagerGroupPreviewHandler(
                view, state, mock(TelegramMessages.class), mock(AppUserRepo.class), balanceService, userService);

        AppUser demoted = new AppUser();
        demoted.setTelegramId(ATTACKER_ID);
        when(userService.getById(ATTACKER_ID)).thenReturn(demoted);
        state.updateBalanceEdit(ATTACKER_ID, state.getOrCreateBalanceEdit(ATTACKER_ID).withSelectedBalanceId(5L));

        // Regular text message (null UsersShared) does not throw NPE
        UserState addState = userState(ATTACKER_ID, States.MANAGER_GROUPS_ACTION_ADD_USERS, UserRole.USER);
        assertDoesNotThrow(() -> managerHandler.handleUsers_end(addState, textMessage("hello")));

        // UsersShared from demoted manager is blocked without calling balanceService
        Update sharedUpdate = usersSharedUpdate(300L);
        managerHandler.handleUsers_end(addState, sharedUpdate);
        verifyNoInteractions(balanceService);
        verify(view, atLeastOnce()).userNotManager(addState);
    }

    @Test
    void stateHandlerRegistryAutomaticallyRequiresAdminForAllAdminStates() throws Exception {
        StateHandlerRegistry registry = new StateHandlerRegistry();
        Method method = UsersActionHandler.class.getMethod("confirmDeactivateUser", UserState.class, Update.class);
        MatchState annotation = method.getAnnotation(MatchState.class);
        assertFalse(annotation.forAdmin());

        registry.register(annotation, method, new Object());
        var handlers = registry.getHandlers(States.ADMIN_MANAGE_USER_ACTION_DEACTIVATE_CONFIRM, UpdateType.CALLBACK_QUERY);
        assertEquals(1, handlers.size());

        Update confirmYes = callback(InlineMenuCallbacks.CONFIRM_YES);
        assertFalse(handlers.getFirst().matches(userState(ATTACKER_ID, States.ADMIN_MANAGE_USER_ACTION_DEACTIVATE_CONFIRM, UserRole.USER), confirmYes));
        assertTrue(handlers.getFirst().matches(userState(ATTACKER_ID, States.ADMIN_MANAGE_USER_ACTION_DEACTIVATE_CONFIRM, UserRole.ADMIN), confirmYes));
    }

    @Test
    void webhookControllersValidateHmacWithConstantTimeComparison() throws Exception {
        Gson gson = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
        Map<String, Object> body = Map.of("serial", "order-1", "status", 40);
        String json = gson.toJson(new TreeMap<>(body));
        String ts = "1700000000";
        String secret = "test-secret";
        String validSig = new HmacUtils(HmacAlgorithms.HMAC_SHA_256, secret).hmacHex(ts + "&" + json);

        ItrxService itrxService = mock(ItrxService.class);
        ItrxCallbackController itrxController = new ItrxCallbackController();
        ReflectionTestUtils.setField(itrxController, "apiSecret", secret);
        ReflectionTestUtils.setField(itrxController, "itrxService", itrxService);

        ResponseEntity<?> unauthorized = itrxController.handleCallback(ts, "bad-sig", body);
        assertEquals(401, unauthorized.getStatusCode().value());
        ResponseEntity<?> nullSig = itrxController.handleCallback(ts, null, body);
        assertEquals(401, nullSig.getStatusCode().value());
        ResponseEntity<?> ok = itrxController.handleCallback(ts, validSig, body);
        assertEquals(200, ok.getStatusCode().value());
        verify(itrxService, times(1)).processCallback(any(), eq(EnergyProviderName.ITRX));

        TrxxCallbackController trxxController = new TrxxCallbackController();
        ReflectionTestUtils.setField(trxxController, "apiSecret", secret);
        ReflectionTestUtils.setField(trxxController, "itrxService", itrxService);

        assertEquals(401, trxxController.handleCallback(ts, "bad-sig", body).getStatusCode().value());
        assertEquals(200, trxxController.handleCallback(ts, validSig, body).getStatusCode().value());
        verify(itrxService, times(1)).processCallback(any(), eq(EnergyProviderName.TRXX));
    }

    private UserState userState(long telegramId, States s, UserRole role) {
        UserState userState = UserStateInMem.builder()
                .telegramId(telegramId)
                .chatId(telegramId)
                .menuMessageId(10)
                .role(role)
                .state(s)
                .build();
        state.updateUserState(telegramId, userState);
        return userState;
    }

    private Update callback(String data) {
        CallbackQuery cb = new CallbackQuery();
        cb.setId("cb-1");
        cb.setData(data);
        Update u = new Update();
        u.setCallbackQuery(cb);
        return u;
    }

    private Update textMessage(String text) {
        Message m = new Message();
        m.setText(text);
        Update u = new Update();
        u.setMessage(m);
        return u;
    }

    private Update usersSharedUpdate(long sharedUserId) {
        UserShared su = new UserShared(sharedUserId);
        UsersShared us = new UsersShared("1", List.of(su));
        Message m = new Message();
        m.setUsersShared(us);
        Update u = new Update();
        u.setMessage(m);
        return u;
    }
}
