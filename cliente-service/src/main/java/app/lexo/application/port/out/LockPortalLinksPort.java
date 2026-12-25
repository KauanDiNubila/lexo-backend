package app.lexo.application.port.out;

import app.lexo.domain.Client;
import app.lexo.domain.OrganizationId;

import java.time.Instant;
import java.util.List;

public interface LockPortalLinksPort {

    List<Client> lockActiveCreatedBy(OrganizationId organizationId, String userId, Instant now);
}
