package app.lexo.application.service;

import app.lexo.application.port.in.AuditEntryResponse;
import app.lexo.application.port.in.ListAuditEntriesQuery;
import app.lexo.application.port.out.LoadLatestAuditEntriesPort;
import app.lexo.domain.AuditEntry;
import app.lexo.domain.AuditEntryId;
import app.lexo.domain.OrganizationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@Transactional(readOnly = true)
class AuditEntryQueryService implements ListAuditEntriesQuery {

    private static final int PAGE = 200;

    private final LoadLatestAuditEntriesPort loadLatestAuditEntriesPort;

    AuditEntryQueryService(LoadLatestAuditEntriesPort loadLatestAuditEntriesPort) {
        this.loadLatestAuditEntriesPort = loadLatestAuditEntriesPort;
    }

    @Override
    public List<AuditEntryResponse> latest(OrganizationId organizationId) {
        return toResponse(loadLatestAuditEntriesPort.latest(organizationId, PAGE));
    }

    @Override
    public List<AuditEntryResponse> latestUntil(OrganizationId organizationId, Instant until) {
        return toResponse(loadLatestAuditEntriesPort.latestUntil(organizationId, until, PAGE));
    }

    @Override
    public List<AuditEntryResponse> olderThan(OrganizationId organizationId, AuditEntryId entryId) {
        return toResponse(loadLatestAuditEntriesPort.olderThan(organizationId, entryId, PAGE));
    }

    private static List<AuditEntryResponse> toResponse(List<AuditEntry> entries) {
        return entries.stream().map(AuditEntryResponse::of).toList();
    }
}
