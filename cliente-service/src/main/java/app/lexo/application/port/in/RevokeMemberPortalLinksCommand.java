package app.lexo.application.port.in;

import app.lexo.domain.OrganizationId;

public record RevokeMemberPortalLinksCommand(OrganizationId organizationId, String memberId, Actor actor) {
}
