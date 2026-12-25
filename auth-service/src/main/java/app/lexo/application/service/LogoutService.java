package app.lexo.application.service;

import app.lexo.application.port.in.LogoutCommand;
import app.lexo.application.port.in.LogoutUseCase;
import app.lexo.application.port.out.LoadRefreshTokenPort;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.SaveRefreshTokenPort;
import app.lexo.domain.RefreshToken;
import app.lexo.domain.TokenSecret;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@Transactional
class LogoutService implements LogoutUseCase {

    private final LoadRefreshTokenPort loadRefreshTokenPort;
    private final SaveRefreshTokenPort saveRefreshTokenPort;
    private final LockUserPort lockUserPort;
    private final SessionTerminator terminator;
    private final Clock clock;

    LogoutService(LoadRefreshTokenPort loadRefreshTokenPort, SaveRefreshTokenPort saveRefreshTokenPort,
                  LockUserPort lockUserPort, SessionTerminator terminator, Clock clock) {
        this.loadRefreshTokenPort = loadRefreshTokenPort;
        this.saveRefreshTokenPort = saveRefreshTokenPort;
        this.lockUserPort = lockUserPort;
        this.terminator = terminator;
        this.clock = clock;
    }

    @Override
    public void logout(LogoutCommand command) {
        String raw = command.refreshToken();
        if (raw == null || raw.isBlank()) {
            return;
        }
        String tokenHash = TokenSecret.hash(raw);
        loadRefreshTokenPort.ownerOf(tokenHash).ifPresent(lockUserPort::lock);
        loadRefreshTokenPort.byHash(tokenHash).ifPresent(this::end);
    }

    private void end(RefreshToken token) {
        if (token.isRevoked()) {
            terminator.endAllAfterReuse(token.userId());
            return;
        }
        token.revoke(clock.instant());
        saveRefreshTokenPort.save(token);
    }
}
