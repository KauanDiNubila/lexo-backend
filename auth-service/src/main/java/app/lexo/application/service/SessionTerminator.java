package app.lexo.application.service;

import app.lexo.application.port.out.EndSessionsPort;
import app.lexo.application.port.out.RevokeAccessTokensPort;
import app.lexo.domain.UserId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
class SessionTerminator {

    private static final Logger log = LoggerFactory.getLogger(SessionTerminator.class);

    private final EndSessionsPort endSessionsPort;
    private final RevokeAccessTokensPort revokeAccessTokensPort;
    private final Clock clock;

    SessionTerminator(EndSessionsPort endSessionsPort,
                      RevokeAccessTokensPort revokeAccessTokensPort, Clock clock) {
        this.endSessionsPort = endSessionsPort;
        this.revokeAccessTokensPort = revokeAccessTokensPort;
        this.clock = clock;
    }

    void endAllAfterReuse(UserId userId) {
        int removed = endSessionsPort.endAllOf(userId);
        log.warn("[session] used refresh token presented again for user {}, {} token(s) removed on suspicion of theft",
                userId.value(), removed);
    }

    void endAllOf(UserId userId) {
        endSessionsPort.endAllOf(userId);
        revokeAccessTokensPort.revokeIssuedUpTo(userId, clock.instant());
    }
}
