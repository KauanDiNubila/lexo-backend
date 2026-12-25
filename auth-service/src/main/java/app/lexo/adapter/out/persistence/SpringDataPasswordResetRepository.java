package app.lexo.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

interface SpringDataPasswordResetRepository extends JpaRepository<PasswordResetJpaEntity, String> {

    Optional<PasswordResetJpaEntity> findByTokenHash(String tokenHash);

    @Query("select r.userId from PasswordResetJpaEntity r where r.tokenHash = :tokenHash")
    Optional<String> findUserIdByTokenHash(@Param("tokenHash") String tokenHash);

    void deleteByUserId(String userId);

    void deleteByUserIdAndExpiresAtBefore(String userId, Instant now);
}
