package app.lexo.application.service;

import app.lexo.application.PortalSettings;
import app.lexo.application.port.in.GeneratePortalLinkCommand;
import app.lexo.application.port.in.GeneratePortalLinkUseCase;
import app.lexo.application.port.in.PortalLinkResponse;
import app.lexo.application.port.out.ClientEvent;
import app.lexo.application.port.out.LockClientPort;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveClientPort;
import app.lexo.domain.Client;
import app.lexo.domain.ClientNotFoundException;
import app.lexo.domain.PortalIssuer;
import app.lexo.domain.PortalToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@Transactional
class GeneratePortalLinkService implements GeneratePortalLinkUseCase {

    private final LockClientPort lockClientPort;
    private final SaveClientPort saveClientPort;
    private final PublishEventPort publishEventPort;
    private final Clock clock;
    private final PortalSettings settings;

    GeneratePortalLinkService(LockClientPort lockClientPort, SaveClientPort saveClientPort,
                             PublishEventPort publishEventPort, Clock clock, PortalSettings settings) {
        this.lockClientPort = lockClientPort;
        this.saveClientPort = saveClientPort;
        this.publishEventPort = publishEventPort;
        this.clock = clock;
        this.settings = settings;
    }

    @Override
    public PortalLinkResponse generate(GeneratePortalLinkCommand command) {
        Client client = lockClientPort.lock(command.organizationId(), command.clientId())
                .orElseThrow(ClientNotFoundException::new);
        String token = PortalToken.generate();
        client.generatePortalLink(PortalToken.hash(token), clock.instant(), settings.validityDays(),
                new PortalIssuer(command.actor().userId(), command.actor().name()));
        saveClientPort.save(client);
        publishEventPort.publish(ClientEvent.portalLinkCreated(client, command.actor()));
        return new PortalLinkResponse(token);
    }
}
