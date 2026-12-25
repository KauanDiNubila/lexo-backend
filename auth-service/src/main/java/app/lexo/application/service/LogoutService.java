package app.lexo.application.service;

import app.lexo.application.port.in.LogoutCommand;
import app.lexo.application.port.in.LogoutUseCase;
import app.lexo.application.port.out.EndSessionsPort;
import app.lexo.application.port.out.LoadRefreshTokenPort;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.domain.RefreshToken;
import app.lexo.domain.TokenSecret;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@Transactional
class LogoutService implements LogoutUseCase {

    private final LoadRefreshTokenPort loadRefreshTokenPort;
    private final EndSessionsPort endSessionsPort;
    private final LockUserPort lockUserPort;
    private final SessionTerminator terminator;

    LogoutService(LoadRefreshTokenPort loadRefreshTokenPort, EndSessionsPort endSessionsPort,
                  LockUserPort lockUserPort, SessionTerminator terminator) {
        this.loadRefreshTokenPort = loadRefreshTokenPort;
        this.endSessionsPort = endSessionsPort;
        this.lockUserPort = lockUserPort;
        this.terminator = terminator;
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
        } else {
            endSessionsPort.end(token);
        }
    }
}
