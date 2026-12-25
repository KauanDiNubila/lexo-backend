package app.lexo.application.service;

import app.lexo.application.port.out.SecretCipherPort;
import app.lexo.application.port.out.TotpPort;
import app.lexo.application.port.out.UseTwoFactorStepPort;
import app.lexo.domain.User;
import org.springframework.stereotype.Component;

import java.util.OptionalLong;

@Component
class TwoFactorCheck {

    private final SecretCipherPort secretCipherPort;
    private final TotpPort totpPort;
    private final UseTwoFactorStepPort useTwoFactorStepPort;

    TwoFactorCheck(SecretCipherPort secretCipherPort, TotpPort totpPort, UseTwoFactorStepPort useTwoFactorStepPort) {
        this.secretCipherPort = secretCipherPort;
        this.totpPort = totpPort;
        this.useTwoFactorStepPort = useTwoFactorStepPort;
    }

    boolean acceptsOnce(User user, String code) {
        OptionalLong step = totpPort.matchingStep(secretCipherPort.decrypt(user.twoFactorSecret()), code);
        return step.isPresent() && useTwoFactorStepPort.use(user.id(), step.getAsLong());
    }
}
