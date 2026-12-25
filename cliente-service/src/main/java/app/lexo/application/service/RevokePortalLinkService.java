package app.lexo.application.service;

import app.lexo.application.port.in.RevokePortalLinkCommand;
import app.lexo.application.port.in.RevokePortalLinkUseCase;
import app.lexo.application.port.out.ClientEvent;
import app.lexo.application.port.out.LockClientPort;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveClientPort;
import app.lexo.domain.Client;
import app.lexo.domain.ClientNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class RevokePortalLinkService implements RevokePortalLinkUseCase {

    private final LockClientPort lockClientPort;
    private final SaveClientPort saveClientPort;
    private final PublishEventPort publishEventPort;

    RevokePortalLinkService(LockClientPort lockClientPort, SaveClientPort saveClientPort,
                            PublishEventPort publishEventPort) {
        this.lockClientPort = lockClientPort;
        this.saveClientPort = saveClientPort;
        this.publishEventPort = publishEventPort;
    }

    @Override
    public void revoke(RevokePortalLinkCommand command) {
        Client client = lockClientPort.lock(command.organizationId(), command.clientId())
                .orElseThrow(ClientNotFoundException::new);
        if (!client.hasPortalLink()) {
            return;
        }

        client.revokePortalLink();
        saveClientPort.save(client);
        publishEventPort.publish(ClientEvent.portalLinkRevoked(client, command.actor()));
    }
}
