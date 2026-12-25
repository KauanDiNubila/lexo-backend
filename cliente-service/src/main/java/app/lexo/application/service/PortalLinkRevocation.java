package app.lexo.application.service;

import app.lexo.application.port.in.Actor;
import app.lexo.application.port.out.ClientEvent;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveClientPort;
import app.lexo.domain.Client;
import org.springframework.stereotype.Component;

@Component
class PortalLinkRevocation {

    private final SaveClientPort saveClientPort;
    private final PublishEventPort publishEventPort;

    PortalLinkRevocation(SaveClientPort saveClientPort, PublishEventPort publishEventPort) {
        this.saveClientPort = saveClientPort;
        this.publishEventPort = publishEventPort;
    }

    void revoke(Client client, Actor actor) {
        client.revokePortalLink();
        saveClientPort.save(client);
        publishEventPort.publish(ClientEvent.portalLinkRevoked(client, actor));
    }
}
