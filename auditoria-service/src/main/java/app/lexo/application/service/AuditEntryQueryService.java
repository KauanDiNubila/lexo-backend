package app.lexo.application.service;

import app.lexo.application.port.in.AuditEntryResponse;
import app.lexo.application.port.in.AuditPosition;
import app.lexo.application.port.in.ListAuditEntriesQuery;
import app.lexo.application.port.out.LoadAuditEntriesPort;
import app.lexo.domain.OrganizationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
class AuditEntryQueryService implements ListAuditEntriesQuery {

    private static final int PAGE = 200;

    private final LoadAuditEntriesPort loadAuditEntriesPort;

    AuditEntryQueryService(LoadAuditEntriesPort loadAuditEntriesPort) {
        this.loadAuditEntriesPort = loadAuditEntriesPort;
    }

    @Override
    public List<AuditEntryResponse> list(OrganizationId organizationId, AuditPosition from) {
        return loadAuditEntriesPort.newestFirst(organizationId, from, PAGE).stream()
                .map(AuditEntryResponse::of)
                .toList();
    }
}
