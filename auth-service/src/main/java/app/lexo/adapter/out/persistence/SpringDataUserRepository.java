package app.lexo.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface SpringDataUserRepository extends JpaRepository<UserJpaEntity, String> {

    Optional<UserJpaEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    List<UserJpaEntity> findByOrganizationIdOrderByNameAsc(String organizationId);

    Optional<UserJpaEntity> findByIdAndOrganizationId(String id, String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<UserJpaEntity> findWithLockById(String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<UserJpaEntity> findWithLockByIdAndOrganizationId(String id, String organizationId);

    @Modifying
    @Query("update UserJpaEntity u set u.totpLastStep = :step "
            + "where u.id = :id and (u.totpLastStep is null or u.totpLastStep < :step)")
    int useTotpStep(@Param("id") String id, @Param("step") long step);

    boolean existsByIdAndOrganizationId(String id, String organizationId);

    long countByOrganizationId(String organizationId);

    void deleteByIdAndOrganizationId(String id, String organizationId);
}
