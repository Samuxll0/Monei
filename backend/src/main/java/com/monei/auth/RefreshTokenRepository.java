package com.monei.auth;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repositorio para gestionar el ciclo de vida y rotación de refresh tokens.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByFamilyId(String familyId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE RefreshToken t SET t.revokedAt = :revokedAt, t.updatedAt = :revokedAt WHERE t.familyId = :familyId AND t.revokedAt IS NULL")
    int revokeActiveByFamilyId(@Param("familyId") String familyId, @Param("revokedAt") Instant revokedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE RefreshToken t SET t.revokedAt = :revokedAt, t.updatedAt = :revokedAt WHERE t.userId = :userId AND t.revokedAt IS NULL")
    int revokeAllActiveByUserId(@Param("userId") Long userId, @Param("revokedAt") Instant revokedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE RefreshToken t SET t.revokedAt = :revokedAt, t.updatedAt = :revokedAt WHERE t.userId = :userId AND t.familyId <> :currentFamilyId AND t.revokedAt IS NULL")
    int revokeAllActiveByUserIdExceptFamily(
            @Param("userId") Long userId,
            @Param("currentFamilyId") String currentFamilyId,
            @Param("revokedAt") Instant revokedAt);
}
