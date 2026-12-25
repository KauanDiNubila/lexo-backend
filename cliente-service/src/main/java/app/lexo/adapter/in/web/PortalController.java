package app.lexo.adapter.in.web;

import app.lexo.application.port.in.ClientOption;
import app.lexo.application.port.in.GetPortalQuery;
import app.lexo.application.port.in.GeneratePortalLinkCommand;
import app.lexo.application.port.in.GeneratePortalLinkUseCase;
import app.lexo.application.port.in.ListPortalLinksQuery;
import app.lexo.application.port.in.PortalLinkResponse;
import app.lexo.application.port.in.PortalResponse;
import app.lexo.application.port.in.RevokeMemberPortalLinksCommand;
import app.lexo.application.port.in.RevokeMemberPortalLinksUseCase;
import app.lexo.application.port.in.RevokePortalLinkCommand;
import app.lexo.application.port.in.RevokePortalLinkUseCase;
import app.lexo.common.security.AuthUser;
import app.lexo.domain.ClientId;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PortalController {

    private final GeneratePortalLinkUseCase generateLink;
    private final RevokePortalLinkUseCase revokeLink;
    private final GetPortalQuery getPortal;
    private final ListPortalLinksQuery listLinks;
    private final RevokeMemberPortalLinksUseCase revokeMemberLinks;

    PortalController(GeneratePortalLinkUseCase generateLink, RevokePortalLinkUseCase revokeLink,
                     GetPortalQuery getPortal, ListPortalLinksQuery listLinks,
                     RevokeMemberPortalLinksUseCase revokeMemberLinks) {
        this.generateLink = generateLink;
        this.revokeLink = revokeLink;
        this.getPortal = getPortal;
        this.listLinks = listLinks;
        this.revokeMemberLinks = revokeMemberLinks;
    }

    @PostMapping("/api/clientes/{id}/portal")
    @PreAuthorize("hasRole('ADVOGADO')")
    PortalLinkResponse generate(@AuthenticationPrincipal AuthUser me, @PathVariable String id) {
        return generateLink.generate(new GeneratePortalLinkCommand(Identity.organization(me), new ClientId(id),
                Identity.actor(me)));
    }

    @DeleteMapping("/api/clientes/{id}/portal")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@AuthenticationPrincipal AuthUser me, @PathVariable String id) {
        revokeLink.revoke(new RevokePortalLinkCommand(Identity.organization(me), new ClientId(id), Identity.actor(me)));
    }

    @GetMapping("/api/clientes/portais")
    @PreAuthorize("hasRole('ADMIN')")
    List<ClientOption> createdBy(@AuthenticationPrincipal AuthUser me, @RequestParam("criadoPor") String userId) {
        return listLinks.activeCreatedBy(Identity.organization(me), userId);
    }

    @DeleteMapping("/api/clientes/portais")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    void revokeCreatedBy(@AuthenticationPrincipal AuthUser me, @RequestParam("criadoPor") String userId) {
        revokeMemberLinks.revokeAll(
                new RevokeMemberPortalLinksCommand(Identity.organization(me), userId, Identity.actor(me)));
    }

    @GetMapping("/api/portal/{token}")
    PortalResponse portal(@PathVariable String token) {
        return getPortal.get(token);
    }
}
