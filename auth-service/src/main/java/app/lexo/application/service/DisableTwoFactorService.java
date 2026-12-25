package app.lexo.application.service;

import app.lexo.application.port.in.DisableTwoFactorCommand;
import app.lexo.application.port.in.DisableTwoFactorUseCase;
import app.lexo.application.port.out.AccountEvent;
import app.lexo.application.port.out.AttemptCounterPort;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveUserPort;
import app.lexo.application.port.out.SendTwoFactorEmailPort;
import app.lexo.application.port.out.TwoFactorChangedEmail;
import app.lexo.common.error.InvalidDataException;
import app.lexo.common.error.TooManyRequestsException;
import app.lexo.domain.UnknownSessionUserException;
import app.lexo.domain.User;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class DisableTwoFactorService implements DisableTwoFactorUseCase {

    private static final int ATTEMPTS = 5;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final LockUserPort lockUserPort;
    private final SaveUserPort saveUserPort;
    private final AttemptCounterPort attemptCounterPort;
    private final TwoFactorCheck twoFactorCheck;
    private final SessionTerminator sessions;
    private final PublishEventPort publishEventPort;
    private final SendTwoFactorEmailPort sendTwoFactorEmailPort;

    DisableTwoFactorService(LockUserPort lockUserPort, SaveUserPort saveUserPort,
                            AttemptCounterPort attemptCounterPort, TwoFactorCheck twoFactorCheck,
                            SessionTerminator sessions, PublishEventPort publishEventPort,
                            SendTwoFactorEmailPort sendTwoFactorEmailPort) {
        this.lockUserPort = lockUserPort;
        this.saveUserPort = saveUserPort;
        this.attemptCounterPort = attemptCounterPort;
        this.twoFactorCheck = twoFactorCheck;
        this.sessions = sessions;
        this.publishEventPort = publishEventPort;
        this.sendTwoFactorEmailPort = sendTwoFactorEmailPort;
    }

    @Override
    public void disable(DisableTwoFactorCommand command) {
        String attemptsKey = "two-factor-disable:" + command.actor().userId().value();
        if (!attemptCounterPort.register(attemptsKey, ATTEMPTS, WINDOW)) {
            throw new TooManyRequestsException("Muitas tentativas. Tente novamente em alguns minutos.");
        }

        User user = lockUserPort.lockInOrganization(command.organizationId(), command.actor().userId())
                .orElseThrow(UnknownSessionUserException::new);
        if (!user.hasTwoFactorSecret()) {
            throw new InvalidDataException("2FA não está ativado.");
        }
        if (!twoFactorCheck.acceptsOnce(user, command.code())) {
            throw new InvalidDataException("Código inválido.");
        }
        user.disableTwoFactor();
        saveUserPort.save(user);
        attemptCounterPort.reset(attemptsKey);
        sessions.endAllOf(user.id());
        publishEventPort.publish(AccountEvent.twoFactorDisabled(command.organizationId(), command.actor()));
        sendTwoFactorEmailPort.sendChangedNotice(new TwoFactorChangedEmail(user.email(), user.name(), false));
    }
}
