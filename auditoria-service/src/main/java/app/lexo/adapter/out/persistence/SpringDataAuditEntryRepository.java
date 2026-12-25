package app.lexo.adapter.out.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface SpringDataAuditEntryRepository extends JpaRepository<AuditEntryJpaEntity, String> {

    List<AuditEntryJpaEntity> findByOrganizationId(String organizationId, Pageable pageable);

    List<AuditEntryJpaEntity> findByOrganizationIdAndCreatedAtLessThanEqual(String organizationId, Instant until,
                                                                            Pageable pageable);

    @Query("select e from AuditEntryJpaEntity e, AuditEntryJpaEntity last "
            + "where last.id = :lastId and last.organizationId = :organizationId "
            + "and e.organizationId = :organizationId "
            + "and (e.createdAt < last.createdAt or (e.createdAt = last.createdAt and e.id < last.id))")
    List<AuditEntryJpaEntity> findOlderThan(@Param("organizationId") String organizationId,
                                            @Param("lastId") String lastId, Pageable pageable);
}
