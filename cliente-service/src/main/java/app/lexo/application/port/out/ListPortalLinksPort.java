package app.lexo.application.port.out;

import app.lexo.application.port.in.ClientOption;
import app.lexo.domain.OrganizationId;

import java.time.Instant;
import java.util.List;

public interface ListPortalLinksPort {

    List<ClientOption> activeCreatedBy(OrganizationId organizationId, String userId, Instant now);
}
