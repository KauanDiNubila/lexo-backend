package app.lexo.adapter.in.web;

import app.lexo.application.port.in.AuditEntryResponse;
import app.lexo.application.port.in.ListAuditEntriesQuery;
import app.lexo.common.security.AuthUser;
import app.lexo.domain.AuditEntryId;
import app.lexo.domain.OrganizationId;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/auditoria")
@PreAuthorize("hasRole('ADMIN')")
class AuditController {

    private final ListAuditEntriesQuery listAuditEntries;

    AuditController(ListAuditEntriesQuery listAuditEntries) {
        this.listAuditEntries = listAuditEntries;
    }

    @GetMapping
    List<AuditEntryResponse> list(@AuthenticationPrincipal AuthUser me,
                                  @RequestParam(value = "ate", required = false) Instant until,
                                  @RequestParam(value = "antesDe", required = false) String entryId) {
        OrganizationId organization = Identity.organization(me);
        if (entryId != null && !entryId.isBlank()) {
            return listAuditEntries.olderThan(organization, new AuditEntryId(entryId));
        }
        return until == null
                ? listAuditEntries.latest(organization)
                : listAuditEntries.latestUntil(organization, until);
    }
}
