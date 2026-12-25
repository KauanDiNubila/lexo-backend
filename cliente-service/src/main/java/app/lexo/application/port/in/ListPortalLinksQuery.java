package app.lexo.application.port.in;

import app.lexo.domain.OrganizationId;

import java.util.List;

public interface ListPortalLinksQuery {

    List<ClientOption> activeCreatedBy(OrganizationId organizationId, String userId);
}
