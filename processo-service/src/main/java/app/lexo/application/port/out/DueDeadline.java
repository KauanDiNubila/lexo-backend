package app.lexo.application.port.out;

import app.lexo.domain.CaseId;
import app.lexo.domain.DeadlineId;
import app.lexo.domain.OrganizationId;

import java.time.Instant;

public record DueDeadline(DeadlineId id, OrganizationId organizationId, CaseId caseId, String title, Instant date) {
}
