package app.lexo.application.port.out;

import app.lexo.application.port.in.AuditPosition;
import app.lexo.domain.AuditEntry;
import app.lexo.domain.OrganizationId;

import java.util.List;

public interface LoadAuditEntriesPort {

    List<AuditEntry> newestFirst(OrganizationId organizationId, AuditPosition from, int limit);
}
