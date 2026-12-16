package org.ipan.nrgyrent.domain.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;

import jakarta.persistence.EntityManager;
import org.ipan.nrgyrent.domain.exception.WalletAlreadyExistsException;
import org.ipan.nrgyrent.domain.model.AppUser;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.domain.model.repository.AutoDelegationSessionRepo;
import org.ipan.nrgyrent.domain.model.repository.UserWalletRepo;
import org.ipan.nrgyrent.domain.service.commands.userwallet.AddOrUpdateUserWalletCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserWalletServiceTest {
    private static final long USER_ID = 42L;
    private static final String ADDRESS = "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk";

    private UserWalletRepo userWalletRepo;
    private AutoDelegationSessionRepo autoDelegationSessionRepo;
    private AutoDelegationSessionDeactivator autoDelegationSessionDeactivator;
    private EntityManager entityManager;
    private UserWalletService service;

    @BeforeEach
    void setUp() {
        userWalletRepo = mock(UserWalletRepo.class);
        autoDelegationSessionRepo = mock(AutoDelegationSessionRepo.class);
        autoDelegationSessionDeactivator = mock(AutoDelegationSessionDeactivator.class);
        entityManager = mock(EntityManager.class);
        service = new UserWalletService(userWalletRepo, autoDelegationSessionRepo, autoDelegationSessionDeactivator) {
            @Override
            public EntityManager getEntityManager() {
                return entityManager;
            }
        };
    }

    @Test
    void createWalletThrowsWalletAlreadyExistsExceptionWhenDuplicate() {
        UserWallet existing = new UserWallet();
        existing.setLabel("Trading");
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS))
                .thenReturn(List.of(existing));

        AddOrUpdateUserWalletCommand command = AddOrUpdateUserWalletCommand.builder()
                .userId(USER_ID)
                .walletAddress(ADDRESS)
                .label("Main")
                .build();

        WalletAlreadyExistsException ex =
                assertThrows(WalletAlreadyExistsException.class, () -> service.createWallet(command));
        assertEquals("Trading", ex.getExistingLabel());
        verify(entityManager, never()).persist(any());
    }

    @Test
    void createWalletPersistsNewWallet() {
        AppUser user = new AppUser();
        user.setTelegramId(USER_ID);
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS)).thenReturn(List.of());
        when(userWalletRepo.findMaxSortOrderByUserTelegramId(USER_ID)).thenReturn(null);
        when(entityManager.getReference(AppUser.class, USER_ID)).thenReturn(user);

        AddOrUpdateUserWalletCommand command = AddOrUpdateUserWalletCommand.builder()
                .userId(USER_ID)
                .walletAddress(ADDRESS)
                .label("Main")
                .build();

        UserWallet created = service.createWallet(command);

        assertEquals(ADDRESS, created.getAddress());
        assertEquals("Main", created.getLabel());
        assertNull(created.getSortOrder());
        assertSame(user, created.getUser());
        verify(entityManager).persist(created);
    }

    @Test
    void createWalletAppendsAfterMaxSortOrderWhenUserHasCustomOrder() {
        AppUser user = new AppUser();
        user.setTelegramId(USER_ID);
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS)).thenReturn(List.of());
        when(userWalletRepo.findMaxSortOrderByUserTelegramId(USER_ID)).thenReturn(2);
        when(entityManager.getReference(AppUser.class, USER_ID)).thenReturn(user);

        UserWallet created = service.createWallet(AddOrUpdateUserWalletCommand.builder()
                .userId(USER_ID)
                .walletAddress(ADDRESS)
                .label("Fourth")
                .build());

        assertEquals(3, created.getSortOrder());
        verify(entityManager).persist(created);
    }

    @Test
    void moveWalletUpSwapsWithPreviousAndNormalizesSortOrder() {
        UserWallet w1 = wallet(1L, "One", null);
        UserWallet w2 = wallet(2L, "Two", null);
        UserWallet w3 = wallet(3L, "Three", null);
        when(userWalletRepo.findByUserTelegramIdOrdered(USER_ID)).thenReturn(List.of(w1, w2, w3));

        List<UserWallet> result = service.moveWalletUp(USER_ID, 3L);

        assertEquals(List.of(w1, w3, w2), result);
        assertEquals(0, w1.getSortOrder());
        assertEquals(1, w3.getSortOrder());
        assertEquals(2, w2.getSortOrder());
        verify(userWalletRepo).saveAll(List.of(w1, w3, w2));
    }

    @Test
    void moveWalletDownSwapsWithNextAndNormalizesSortOrder() {
        UserWallet w1 = wallet(1L, "One", 0);
        UserWallet w2 = wallet(2L, "Two", 1);
        UserWallet w3 = wallet(3L, "Three", 2);
        when(userWalletRepo.findByUserTelegramIdOrdered(USER_ID)).thenReturn(List.of(w1, w2, w3));

        List<UserWallet> result = service.moveWalletDown(USER_ID, 1L);

        assertEquals(List.of(w2, w1, w3), result);
        assertEquals(0, w2.getSortOrder());
        assertEquals(1, w1.getSortOrder());
        assertEquals(2, w3.getSortOrder());
        verify(userWalletRepo).saveAll(List.of(w2, w1, w3));
    }

    @Test
    void moveWalletAtBoundaryOrUnknownIdIsNoOp() {
        UserWallet w1 = wallet(1L, "One", 0);
        UserWallet w2 = wallet(2L, "Two", 1);
        when(userWalletRepo.findByUserTelegramIdOrdered(USER_ID)).thenReturn(List.of(w1, w2));

        assertEquals(List.of(w1, w2), service.moveWalletUp(USER_ID, 1L));
        assertEquals(List.of(w1, w2), service.moveWalletDown(USER_ID, 2L));
        assertEquals(List.of(w1, w2), service.moveWalletUp(USER_ID, 999L));
        verify(userWalletRepo, never()).saveAll(any());
    }

    private UserWallet wallet(Long id, String label, Integer sortOrder) {
        UserWallet wallet = new UserWallet();
        wallet.setId(id);
        wallet.setLabel(label);
        wallet.setAddress(ADDRESS);
        wallet.setSortOrder(sortOrder);
        return wallet;
    }
}
