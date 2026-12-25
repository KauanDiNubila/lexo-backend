package app.lexo.application.service;

import app.lexo.application.port.out.RevokeAccessTokensPort;
import app.lexo.application.port.out.RevokeUserRefreshTokensPort;
import app.lexo.domain.UserId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

@Component
class SessionTerminator {

    private static final Logger log = LoggerFactory.getLogger(SessionTerminator.class);

    private final RevokeUserRefreshTokensPort revokeUserRefreshTokensPort;
    private final RevokeAccessTokensPort revokeAccessTokensPort;
    private final Clock clock;

    SessionTerminator(RevokeUserRefreshTokensPort revokeUserRefreshTokensPort,
                      RevokeAccessTokensPort revokeAccessTokensPort, Clock clock) {
        this.revokeUserRefreshTokensPort = revokeUserRefreshTokensPort;
        this.revokeAccessTokensPort = revokeAccessTokensPort;
        this.clock = clock;
    }

    void endAllAfterReuse(UserId userId) {
        int revoked = revokeUserRefreshTokensPort.revokeAll(userId, clock.instant());
        log.warn("[session] revoked refresh token presented again for user {}, {} session(s) revoked on suspicion "
                + "of theft", userId.value(), revoked);
    }

    void endAllOf(UserId userId) {
        Instant now = clock.instant();
        revokeUserRefreshTokensPort.revokeAll(userId, now);
        revokeAccessTokensPort.revokeIssuedUpTo(userId, now);
    }
}
