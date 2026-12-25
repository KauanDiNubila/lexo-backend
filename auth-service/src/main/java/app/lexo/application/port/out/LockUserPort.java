package app.lexo.application.port.out;

import app.lexo.domain.OrganizationId;
import app.lexo.domain.User;
import app.lexo.domain.UserId;

import java.util.Optional;

public interface LockUserPort {

    Optional<User> lock(UserId id);

    Optional<User> lockInOrganization(OrganizationId organizationId, UserId id);
}
