package app.lexo.adapter.out.persistence;

import app.lexo.domain.DeadlineStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface SpringDataDeadlineRepository extends JpaRepository<DeadlineJpaEntity, String> {

    Page<DeadlineJpaEntity> findByOrganizationId(String organizationId, Pageable pageable);

    Page<DeadlineJpaEntity> findByOrganizationIdAndCaseId(String organizationId, String caseId, Pageable pageable);

    long countByOrganizationIdAndStatusAndDateBetween(String organizationId, DeadlineStatus status, Instant start,
                                                      Instant end);

    long countByOrganizationIdAndStatusAndDateBefore(String organizationId, DeadlineStatus status, Instant limit);

    List<DeadlineJpaEntity> findByOrganizationIdAndStatusOrderByDateAsc(String organizationId, DeadlineStatus status,
                                                                        Pageable pageable);

    List<DeadlineJpaEntity> findByCaseIdInAndOrganizationIdOrderByDateAsc(Collection<String> caseIds,
                                                                          String organizationId);

    Optional<DeadlineJpaEntity> findByIdAndOrganizationId(String id, String organizationId);

    long deleteByIdAndOrganizationId(String id, String organizationId);

    @Query("select d.id as id, d.organizationId as organizationId, d.caseId as caseId, d.title as title, "
            + "d.date as date from DeadlineJpaEntity d "
            + "where d.status = :status and d.notifiedAt is null and d.date between :start and :end")
    List<DueDeadlineRow> findDue(@Param("status") DeadlineStatus status, @Param("start") Instant start,
                                 @Param("end") Instant end);

    @Modifying
    @Query("update DeadlineJpaEntity d set d.notifiedAt = :now, d.updatedAt = :now "
            + "where d.id = :id and d.organizationId = :organizationId and d.date = :date and d.status = :status "
            + "and d.notifiedAt is null")
    int markNotified(@Param("id") String id, @Param("organizationId") String organizationId,
                     @Param("date") Instant date, @Param("status") DeadlineStatus status, @Param("now") Instant now);

    long deleteByCaseIdAndOrganizationId(String caseId, String organizationId);
}
