package app.lexo.application.service;

import app.lexo.application.port.in.RevokeMemberPortalLinksCommand;
import app.lexo.application.port.in.RevokeMemberPortalLinksUseCase;
import app.lexo.application.port.out.LockPortalLinksPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@Transactional
class RevokeMemberPortalLinksService implements RevokeMemberPortalLinksUseCase {

    private final LockPortalLinksPort lockPortalLinksPort;
    private final PortalLinkRevocation revocation;
    private final Clock clock;

    RevokeMemberPortalLinksService(LockPortalLinksPort lockPortalLinksPort, PortalLinkRevocation revocation,
                                   Clock clock) {
        this.lockPortalLinksPort = lockPortalLinksPort;
        this.revocation = revocation;
        this.clock = clock;
    }

    @Override
    public void revokeAll(RevokeMemberPortalLinksCommand command) {
        lockPortalLinksPort.lockActiveCreatedBy(command.organizationId(), command.memberId(), clock.instant())
                .forEach(client -> revocation.revoke(client, command.actor()));
    }
}
