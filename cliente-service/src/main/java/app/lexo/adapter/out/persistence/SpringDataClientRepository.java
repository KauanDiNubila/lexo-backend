package app.lexo.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface SpringDataClientRepository
        extends JpaRepository<ClientJpaEntity, String>, JpaSpecificationExecutor<ClientJpaEntity> {

    List<ClientJpaEntity> findByOrganizationIdOrderByNameAsc(String organizationId);

    long countByOrganizationId(String organizationId);

    Optional<ClientJpaEntity> findByIdAndOrganizationId(String id, String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ClientJpaEntity> findWithLockByIdAndOrganizationId(String id, String organizationId);

    List<ClientJpaEntity> findByOrganizationIdAndPortalCreatedByAndPortalTokenExpiresAtAfterOrderByNameAsc(
            String organizationId, String portalCreatedBy, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ClientJpaEntity> findWithLockByOrganizationIdAndPortalCreatedByAndPortalTokenExpiresAtAfterOrderById(
            String organizationId, String portalCreatedBy, Instant now);

    Optional<ClientJpaEntity> findByPortalTokenHash(String portalTokenHash);

    boolean existsByIdAndOrganizationId(String id, String organizationId);
}
