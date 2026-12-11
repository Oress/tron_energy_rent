package org.ipan.nrgyrent.domain.model.repository;

import org.ipan.nrgyrent.domain.model.DashboardSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface DashboardSessionRepo extends JpaRepository<DashboardSession, String> {

    @Query("SELECT s FROM DashboardSession s JOIN FETCH s.user WHERE s.tokenHash = :tokenHash")
    Optional<DashboardSession> findWithUserByTokenHash(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("DELETE FROM DashboardSession s WHERE s.user.telegramId = :telegramId")
    void deleteAllByUserTelegramId(@Param("telegramId") Long telegramId);

    @Modifying
    @Query("DELETE FROM DashboardSession s WHERE s.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
