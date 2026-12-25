package app.lexo.application.service;

import app.lexo.application.port.in.RefreshSessionCommand;
import app.lexo.application.port.in.RefreshSessionUseCase;
import app.lexo.application.port.in.SessionResponse;
import app.lexo.application.port.out.LoadRefreshTokenPort;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.SaveRefreshTokenPort;
import app.lexo.domain.ExpiredRefreshTokenException;
import app.lexo.domain.InvalidRefreshTokenException;
import app.lexo.domain.RefreshToken;
import app.lexo.domain.TokenSecret;
import app.lexo.domain.User;
import app.lexo.domain.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Service
@Transactional(noRollbackFor = {InvalidRefreshTokenException.class, ExpiredRefreshTokenException.class})
class RefreshSessionService implements RefreshSessionUseCase {

    private final LoadRefreshTokenPort loadRefreshTokenPort;
    private final SaveRefreshTokenPort saveRefreshTokenPort;
    private final SessionTerminator terminator;
    private final LockUserPort lockUserPort;
    private final SessionIssuer sessions;
    private final Clock clock;

    RefreshSessionService(LoadRefreshTokenPort loadRefreshTokenPort, SaveRefreshTokenPort saveRefreshTokenPort,
                          SessionTerminator terminator, LockUserPort lockUserPort, SessionIssuer sessions,
                          Clock clock) {
        this.loadRefreshTokenPort = loadRefreshTokenPort;
        this.saveRefreshTokenPort = saveRefreshTokenPort;
        this.terminator = terminator;
        this.lockUserPort = lockUserPort;
        this.sessions = sessions;
        this.clock = clock;
    }

    @Override
    public SessionResponse refresh(RefreshSessionCommand command) {
        String raw = command.refreshToken();
        if (raw == null || raw.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        String tokenHash = TokenSecret.hash(raw);
        UserId owner = loadRefreshTokenPort.ownerOf(tokenHash).orElseThrow(InvalidRefreshTokenException::new);
        Optional<User> user = lockUserPort.lock(owner);
        RefreshToken current = loadRefreshTokenPort.byHash(tokenHash).orElseThrow(InvalidRefreshTokenException::new);
        Instant now = clock.instant();

        if (current.isRevoked()) {
            terminator.endAllAfterReuse(current.userId());
            throw new InvalidRefreshTokenException();
        }
        if (current.isExpiredAt(now)) {
            throw new ExpiredRefreshTokenException();
        }

        current.revoke(now);
        saveRefreshTokenPort.save(current);
        return sessions.start(user.orElseThrow(InvalidRefreshTokenException::new));
    }
}
