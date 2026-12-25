package app.lexo.application.service;

import app.lexo.application.port.in.ClientOption;
import app.lexo.application.port.in.ListPortalLinksQuery;
import app.lexo.application.port.out.ListPortalLinksPort;
import app.lexo.domain.OrganizationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
@Transactional(readOnly = true)
class ListPortalLinksService implements ListPortalLinksQuery {

    private final ListPortalLinksPort listPortalLinksPort;
    private final Clock clock;

    ListPortalLinksService(ListPortalLinksPort listPortalLinksPort, Clock clock) {
        this.listPortalLinksPort = listPortalLinksPort;
        this.clock = clock;
    }

    @Override
    public List<ClientOption> activeCreatedBy(OrganizationId organizationId, String userId) {
        return listPortalLinksPort.activeCreatedBy(organizationId, userId, clock.instant());
    }
}
