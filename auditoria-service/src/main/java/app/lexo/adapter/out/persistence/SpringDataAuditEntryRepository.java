package app.lexo.adapter.out.persistence;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface SpringDataAuditEntryRepository extends JpaRepository<AuditEntryJpaEntity, String> {

    @Query("select e from AuditEntryJpaEntity e where e.organizationId = :organizationId "
            + "and e.createdAt <= :until and (e.createdAt < :until or :beforeId is null or e.id < :beforeId) "
            + "order by e.createdAt desc, e.id desc")
    List<AuditEntryJpaEntity> findNewestFirst(@Param("organizationId") String organizationId,
                                              @Param("until") Instant until, @Param("beforeId") String beforeId,
                                              Limit limit);
}
