package app.lexo.adapter.out.persistence;

import app.lexo.application.port.in.AuditPosition;
import app.lexo.application.port.out.LoadAuditEntriesPort;
import app.lexo.application.port.out.SaveAuditEntryPort;
import app.lexo.domain.AuditEntry;
import app.lexo.domain.OrganizationId;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class AuditEntryPersistenceAdapter implements SaveAuditEntryPort, LoadAuditEntriesPort {

    private final SpringDataAuditEntryRepository repository;

    AuditEntryPersistenceAdapter(SpringDataAuditEntryRepository repository) {
        this.repository = repository;
    }

    @Override
    public AuditEntry save(AuditEntry entry) {
        return AuditEntryMapper.toDomain(repository.save(AuditEntryMapper.toNewEntity(entry)));
    }

    @Override
    public List<AuditEntry> newestFirst(OrganizationId organizationId, AuditPosition from, int limit) {
        return repository.findNewestFirst(organizationId.value(), from.until(), from.beforeId(), Limit.of(limit))
                .stream()
                .map(AuditEntryMapper::toDomain)
                .toList();
    }
}
