package org.ipan.nrgyrent.telegram.handlers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Locale;

import org.ipan.nrgyrent.domain.exception.WalletAlreadyExistsException;
import org.ipan.nrgyrent.domain.model.UserRole;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.domain.model.repository.UserWalletRepo;
import org.ipan.nrgyrent.domain.service.UserWalletService;
import org.ipan.nrgyrent.domain.service.commands.userwallet.AddOrUpdateUserWalletCommand;
import org.ipan.nrgyrent.telegram.States;
import org.ipan.nrgyrent.telegram.i18n.CommonLabels;
import org.ipan.nrgyrent.telegram.i18n.TgUserLocaleProvider;
import org.ipan.nrgyrent.telegram.i18n.WalletLabels;
import org.ipan.nrgyrent.telegram.mapdb.TelegramStateInMem;
import org.ipan.nrgyrent.telegram.mapdb.UserStateInMem;
import org.ipan.nrgyrent.telegram.state.AddWalletState;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.views.CommonViews;
import org.ipan.nrgyrent.telegram.views.WalletsViews;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapdb.DB;
import org.mapdb.DBMaker;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.ApiResponse;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

class UserWalletsHandlerTest {
    private static final long USER_ID = 42L;
    private static final String ADDRESS = "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk";

    private UserWalletService userWalletService;
    private UserWalletRepo userWalletRepo;
    private WalletsViews walletsViews;
    private DB db;
    private TelegramStateInMem state;
    private UserWalletsHandler handler;

    @BeforeEach
    void setUp() {
        userWalletService = mock(UserWalletService.class);
        userWalletRepo = mock(UserWalletRepo.class);
        walletsViews = mock(WalletsViews.class);
        db = DBMaker.memoryDB().make();
        state = new TelegramStateInMem(db, Jackson2ObjectMapperBuilder.json().build());
        handler = new UserWalletsHandler(state, userWalletService, userWalletRepo, walletsViews);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"NEW_WALLET_PROMPT_ADDRESS", "AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS"})
    void duplicateAddressShowsAlreadyExistsAndStaysOnAddressPrompt(States promptState) {
        setUserState(promptState);
        UserWallet existing = new UserWallet();
        existing.setLabel("Main wallet");
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS))
                .thenReturn(List.of(existing));

        handler.handlePromptNewAddress(user(), message(" " + ADDRESS + " "));

        assertEquals(promptState, user().getState());
        verify(walletsViews).updMenuToWalletAlreadyExists(any(), eq("Main wallet"));
        verify(walletsViews, never()).updMenuToPromptWalletLabel(any());
        verifyNoInteractions(userWalletService);
    }

    @ParameterizedTest
    @CsvSource({
            "NEW_WALLET_PROMPT_ADDRESS, NEW_WALLET_PROMPT_LABEL",
            "AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS, AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL"
    })
    void newAddressAdvancesToLabelPrompt(States promptState, States expectedLabelState) {
        setUserState(promptState);
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS)).thenReturn(List.of());

        handler.handlePromptNewAddress(user(), message(" " + ADDRESS + " "));

        assertEquals(expectedLabelState, user().getState());
        assertEquals(ADDRESS, state.getOrCreateAddWalletState(USER_ID).getAddress());
        verify(walletsViews).updMenuToPromptWalletLabel(any());
    }

    @ParameterizedTest
    @CsvSource({
            "NEW_WALLET_PROMPT_LABEL, NEW_WALLET_PROMPT_ADDRESS",
            "AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL, AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS"
    })
    void duplicateExceptionInLabelStepReturnsUserToAddressPrompt(States labelState, States expectedAddressState) {
        setUserState(labelState);
        AddWalletState addWalletState = state.getOrCreateAddWalletState(USER_ID);
        state.updateAddWalletState(USER_ID, addWalletState.withAddress(ADDRESS));
        when(userWalletService.createWallet(any()))
                .thenThrow(WalletAlreadyExistsException.withExistingLabel("Wallet already exists", "Saved wallet"));

        handler.handlePromptNewLabel(user(), message("My Wallet"));

        assertEquals(expectedAddressState, user().getState());
        assertNull(state.getOrCreateAddWalletState(USER_ID).getAddress());
        verify(walletsViews).updMenuToWalletAlreadyExists(any(), eq("Saved wallet"));
        verify(walletsViews, never()).updMenuToAddWalletSuccessMenu(any());
    }

    @Test
    void missingAddressInLabelStepReturnsUserToAddressPrompt() {
        setUserState(States.NEW_WALLET_PROMPT_LABEL);

        handler.handlePromptNewLabel(user(), message("My Wallet"));

        assertEquals(States.NEW_WALLET_PROMPT_ADDRESS, user().getState());
        verify(walletsViews).updMenuToPromptWalletAddress(any());
        verifyNoInteractions(userWalletService);
    }

    @ParameterizedTest
    @CsvSource({
            "NEW_WALLET_PROMPT_LABEL, ADD_WALLETS_SUCCESS",
            "AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL, AUTO_TOPUP_NEW_WALLET_PROMPT_SUCCESS"
    })
    void newWalletCreatesSuccessfullyAndClearsTemporaryState(States labelState, States expectedSuccessState) {
        setUserState(labelState);
        AddWalletState addWalletState = state.getOrCreateAddWalletState(USER_ID);
        state.updateAddWalletState(USER_ID, addWalletState.withAddress(ADDRESS));

        handler.handlePromptNewLabel(user(), message("My Wallet"));

        ArgumentCaptor<AddOrUpdateUserWalletCommand> commandCaptor =
                ArgumentCaptor.forClass(AddOrUpdateUserWalletCommand.class);
        verify(userWalletService).createWallet(commandCaptor.capture());
        assertEquals(USER_ID, commandCaptor.getValue().getUserId());
        assertEquals(ADDRESS, commandCaptor.getValue().getWalletAddress());
        assertEquals("My Wallet", commandCaptor.getValue().getLabel());
        assertEquals(expectedSuccessState, user().getState());
        assertNull(state.getOrCreateAddWalletState(USER_ID).getAddress());
        verify(walletsViews).updMenuToAddWalletSuccessMenu(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru", "uk"})
    void walletAlreadyExistsViewRendersLocalizedPromptAndIgnoresNotModified(String language) throws Exception {
        setUserState(States.NEW_WALLET_PROMPT_ADDRESS);
        var source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        var localeProvider = mock(TgUserLocaleProvider.class);
        when(localeProvider.getUserLocale()).thenReturn(Locale.forLanguageTag(language));

        var walletLabels = new WalletLabels(source, localeProvider);
        var commonLabels = new CommonLabels(source, localeProvider);
        var commonViews = new CommonViews(commonLabels);
        var tgClient = mock(TelegramClient.class);
        var realViews = new WalletsViews(tgClient, commonViews, walletLabels, commonLabels);

        realViews.updMenuToWalletAlreadyExists(user(), "my_wallet*1");

        ArgumentCaptor<EditMessageText> captor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(captor.capture());
        String rendered = captor.getValue().getText();
        assertTrue(rendered.contains(walletLabels.walletAlreadyExists("my\\_wallet\\*1")));
        assertTrue(rendered.contains(walletLabels.promptAddress()));

        reset(tgClient);
        realViews.updMenuToWalletAlreadyExists(user(), null);
        ArgumentCaptor<EditMessageText> fallbackCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(fallbackCaptor.capture());
        assertTrue(fallbackCaptor.getValue().getText().contains(walletLabels.walletAlreadyExists()));
        assertTrue(fallbackCaptor.getValue().getText().contains(walletLabels.promptAddress()));

        TelegramApiRequestException notModified = new TelegramApiRequestException(
                "Error executing editMessageText",
                ApiResponse.builder().ok(false).errorCode(400)
                        .errorDescription("Bad Request: message is not modified").build());
        when(tgClient.execute(any(EditMessageText.class))).thenThrow(notModified);
        assertDoesNotThrow(() -> realViews.updMenuToWalletAlreadyExists(user(), "my_wallet*1"));

        TelegramApiRequestException otherError = new TelegramApiRequestException(
                "Error executing editMessageText",
                ApiResponse.builder().ok(false).errorCode(400)
                        .errorDescription("Bad Request: message to edit not found").build());
        when(tgClient.execute(any(EditMessageText.class))).thenThrow(otherError);
        assertThrows(TelegramApiRequestException.class,
                () -> realViews.updMenuToWalletAlreadyExists(user(), "my_wallet*1"));
    }

    private void setUserState(States currentState) {
        state.updateUserState(USER_ID, UserStateInMem.builder()
                .telegramId(USER_ID)
                .chatId(USER_ID)
                .menuMessageId(10)
                .role(UserRole.USER)
                .state(currentState)
                .build());
    }

    private UserState user() {
        return state.getOrCreateUserState(USER_ID);
    }

    private Update message(String text) {
        Message message = new Message();
        message.setText(text);
        Update update = new Update();
        update.setMessage(message);
        return update;
    }
}
