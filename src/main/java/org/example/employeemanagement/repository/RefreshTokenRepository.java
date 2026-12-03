package org.example.employeemanagement.repository;

import org.example.employeemanagement.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Query("SELECT rt FROM RefreshToken rt LEFT JOIN FETCH rt.employee LEFT JOIN FETCH rt.admin WHERE rt.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashWithPrincipal(@Param("tokenHash") String tokenHash);

    void deleteByEmployeeId(Long employeeId);

    void deleteByAdminId(Long adminId);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.revoked = true OR rt.expiryDate <= :cutoff")
    int deleteUnwantedTokens(@Param("cutoff") Instant cutoff);
}
