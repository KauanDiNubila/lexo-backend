package app.lexo.application.port.in;

import app.lexo.domain.AuditEntryId;
import app.lexo.domain.OrganizationId;

import java.time.Instant;
import java.util.List;

public interface ListAuditEntriesQuery {

    List<AuditEntryResponse> latest(OrganizationId organizationId);

    List<AuditEntryResponse> latestUntil(OrganizationId organizationId, Instant until);

    List<AuditEntryResponse> olderThan(OrganizationId organizationId, AuditEntryId entryId);
}
