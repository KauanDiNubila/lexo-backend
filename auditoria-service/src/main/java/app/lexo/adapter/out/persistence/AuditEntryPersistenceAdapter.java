package app.lexo.adapter.out.persistence;

import app.lexo.application.port.out.LoadLatestAuditEntriesPort;
import app.lexo.application.port.out.SaveAuditEntryPort;
import app.lexo.domain.AuditEntry;
import app.lexo.domain.AuditEntryId;
import app.lexo.domain.OrganizationId;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
class AuditEntryPersistenceAdapter implements SaveAuditEntryPort, LoadLatestAuditEntriesPort {

    private final SpringDataAuditEntryRepository repository;

    AuditEntryPersistenceAdapter(SpringDataAuditEntryRepository repository) {
        this.repository = repository;
    }

    @Override
    public AuditEntry save(AuditEntry entry) {
        return AuditEntryMapper.toDomain(repository.save(AuditEntryMapper.toNewEntity(entry)));
    }

    @Override
    public List<AuditEntry> latest(OrganizationId organizationId, int limit) {
        return toDomain(repository.findByOrganizationId(organizationId.value(), newestFirst(limit)));
    }

    @Override
    public List<AuditEntry> latestUntil(OrganizationId organizationId, Instant until, int limit) {
        return toDomain(repository.findByOrganizationIdAndCreatedAtLessThanEqual(organizationId.value(), until,
                newestFirst(limit)));
    }

    @Override
    public List<AuditEntry> olderThan(OrganizationId organizationId, AuditEntryId entryId, int limit) {
        return toDomain(repository.findOlderThan(organizationId.value(), entryId.value(), newestFirst(limit)));
    }

    private static PageRequest newestFirst(int limit) {
        return PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    }

    private static List<AuditEntry> toDomain(List<AuditEntryJpaEntity> entities) {
        return entities.stream().map(AuditEntryMapper::toDomain).toList();
    }
}
