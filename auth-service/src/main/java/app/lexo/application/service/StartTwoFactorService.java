package app.lexo.application.service;

import app.lexo.application.port.in.StartTwoFactorCommand;
import app.lexo.application.port.in.StartTwoFactorUseCase;
import app.lexo.application.port.in.TwoFactorSetup;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.SaveUserPort;
import app.lexo.application.port.out.SecretCipherPort;
import app.lexo.application.port.out.TotpPort;
import app.lexo.common.error.InvalidDataException;
import app.lexo.domain.UnknownSessionUserException;
import app.lexo.domain.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class StartTwoFactorService implements StartTwoFactorUseCase {

    private final LockUserPort lockUserPort;
    private final SaveUserPort saveUserPort;
    private final SecretCipherPort secretCipherPort;
    private final TotpPort totpPort;

    StartTwoFactorService(LockUserPort lockUserPort, SaveUserPort saveUserPort, SecretCipherPort secretCipherPort,
                          TotpPort totpPort) {
        this.lockUserPort = lockUserPort;
        this.saveUserPort = saveUserPort;
        this.secretCipherPort = secretCipherPort;
        this.totpPort = totpPort;
    }

    @Override
    public TwoFactorSetup start(StartTwoFactorCommand command) {
        User user = lockUserPort.lockInOrganization(command.organizationId(), command.userId())
                .orElseThrow(UnknownSessionUserException::new);
        if (user.requiresTwoFactor()) {
            throw new InvalidDataException(
                    "O 2FA já está ativado. Desative com o código atual antes de configurar outro.");
        }

        String secret = totpPort.generateSecret();
        user.beginTwoFactorSetup(secretCipherPort.encrypt(secret));
        saveUserPort.save(user);
        return new TwoFactorSetup(secret, totpPort.otpauthUri(secret, user.email()));
    }
}
