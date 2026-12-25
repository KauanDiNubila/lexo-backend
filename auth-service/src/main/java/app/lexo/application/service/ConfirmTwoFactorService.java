package app.lexo.application.service;

import app.lexo.application.port.in.ConfirmTwoFactorCommand;
import app.lexo.application.port.in.ConfirmTwoFactorUseCase;
import app.lexo.application.port.out.AccountEvent;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveUserPort;
import app.lexo.application.port.out.SecretCipherPort;
import app.lexo.application.port.out.SendTwoFactorEmailPort;
import app.lexo.application.port.out.TotpPort;
import app.lexo.application.port.out.TwoFactorChangedEmail;
import app.lexo.common.error.InvalidDataException;
import app.lexo.domain.UnknownSessionUserException;
import app.lexo.domain.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class ConfirmTwoFactorService implements ConfirmTwoFactorUseCase {

    private final LockUserPort lockUserPort;
    private final SaveUserPort saveUserPort;
    private final SecretCipherPort secretCipherPort;
    private final TotpPort totpPort;
    private final SessionTerminator sessions;
    private final PublishEventPort publishEventPort;
    private final SendTwoFactorEmailPort sendTwoFactorEmailPort;

    ConfirmTwoFactorService(LockUserPort lockUserPort, SaveUserPort saveUserPort, SecretCipherPort secretCipherPort,
                            TotpPort totpPort, SessionTerminator sessions, PublishEventPort publishEventPort,
                            SendTwoFactorEmailPort sendTwoFactorEmailPort) {
        this.lockUserPort = lockUserPort;
        this.saveUserPort = saveUserPort;
        this.secretCipherPort = secretCipherPort;
        this.totpPort = totpPort;
        this.sessions = sessions;
        this.publishEventPort = publishEventPort;
        this.sendTwoFactorEmailPort = sendTwoFactorEmailPort;
    }

    @Override
    public void confirm(ConfirmTwoFactorCommand command) {
        User user = lockUserPort.lockInOrganization(command.organizationId(), command.actor().userId())
                .orElseThrow(UnknownSessionUserException::new);
        String pending = user.pendingTwoFactorSecret()
                .orElseThrow(() -> new InvalidDataException("Sessão expirada. Reinicie o processo."));
        if (totpPort.matchingStep(secretCipherPort.decrypt(pending), command.code()).isEmpty()) {
            throw new InvalidDataException("Código inválido. Tente novamente.");
        }
        user.confirmTwoFactorSetup();
        saveUserPort.save(user);
        sessions.endAllOf(user.id());
        publishEventPort.publish(AccountEvent.twoFactorEnabled(command.organizationId(), command.actor()));
        sendTwoFactorEmailPort.sendChangedNotice(new TwoFactorChangedEmail(user.email(), user.name(), true));
    }
}
