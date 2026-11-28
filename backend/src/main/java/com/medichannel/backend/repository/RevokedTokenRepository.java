package com.medichannel.backend.repository;

import com.medichannel.backend.entity.RevokedToken;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RevokedTokenRepository extends JpaRepository<RevokedToken, String> {

    @Modifying
    @Query(
            value = """
                    INSERT INTO public.revoked_tokens (jti, revoked_at, expires_at)
                    VALUES (:jti, :revokedAt, :expiresAt)
                    ON CONFLICT (jti) DO NOTHING
                    """,
            nativeQuery = true)
    int insertIfAbsent(
            @Param("jti") String jti,
            @Param("revokedAt") OffsetDateTime revokedAt,
            @Param("expiresAt") OffsetDateTime expiresAt);
}
