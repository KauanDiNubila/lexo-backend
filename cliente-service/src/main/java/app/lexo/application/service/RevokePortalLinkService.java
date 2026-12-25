package app.lexo.application.service;

import app.lexo.application.port.in.RevokePortalLinkCommand;
import app.lexo.application.port.in.RevokePortalLinkUseCase;
import app.lexo.application.port.out.LockClientPort;
import app.lexo.domain.Client;
import app.lexo.domain.ClientNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class RevokePortalLinkService implements RevokePortalLinkUseCase {

    private final LockClientPort lockClientPort;
    private final PortalLinkRevocation revocation;

    RevokePortalLinkService(LockClientPort lockClientPort, PortalLinkRevocation revocation) {
        this.lockClientPort = lockClientPort;
        this.revocation = revocation;
    }

    @Override
    public void revoke(RevokePortalLinkCommand command) {
        Client client = lockClientPort.lock(command.organizationId(), command.clientId())
                .orElseThrow(ClientNotFoundException::new);
        if (client.hasPortalLink()) {
            revocation.revoke(client, command.actor());
        }
    }
}
