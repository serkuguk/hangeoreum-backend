package com.hangeoreum.api.identity.infrastructure;

import com.hangeoreum.api.identity.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Query("select t.userId from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<UUID> findUserIdByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    @Modifying
    @Query("update RefreshToken t set t.revoked = true, t.revokedAt = :now where t.userId = :userId and t.revoked = false")
    void revokeAllForUser(UUID userId, java.time.Instant now);

    @Modifying
    @Query("update RefreshToken t set t.revoked = true, t.revokedAt = :now where t.familyId = :familyId and t.revoked = false")
    void revokeFamily(UUID familyId, java.time.Instant now);

    boolean existsByFamilyIdAndRevokedFalse(UUID familyId);
}
