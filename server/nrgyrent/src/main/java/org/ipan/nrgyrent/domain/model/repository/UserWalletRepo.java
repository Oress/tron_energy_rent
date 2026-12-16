package org.ipan.nrgyrent.domain.model.repository;

import org.ipan.nrgyrent.domain.model.UserWallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserWalletRepo extends JpaRepository<UserWallet, Long> {
    @Query("select w from UserWallet w where w.user.telegramId = :userTelegramId order by w.sortOrder asc nulls last, w.createdAt asc, w.id asc")
    List<UserWallet> findByUserTelegramIdOrdered(@Param("userTelegramId") Long userTelegramId);

    @Query("select max(w.sortOrder) from UserWallet w where w.user.telegramId = :userTelegramId")
    Integer findMaxSortOrderByUserTelegramId(@Param("userTelegramId") Long userTelegramId);

    List<UserWallet> findByUserTelegramIdAndAddress(Long userId, String address);
}
