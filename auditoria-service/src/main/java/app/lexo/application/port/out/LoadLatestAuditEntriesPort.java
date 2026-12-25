package app.lexo.application.port.out;

import app.lexo.domain.AuditEntry;
import app.lexo.domain.AuditEntryId;
import app.lexo.domain.OrganizationId;

import java.time.Instant;
import java.util.List;

public interface LoadLatestAuditEntriesPort {

    List<AuditEntry> latest(OrganizationId organizationId, int limit);

    List<AuditEntry> latestUntil(OrganizationId organizationId, Instant until, int limit);

    List<AuditEntry> olderThan(OrganizationId organizationId, AuditEntryId entryId, int limit);
}
