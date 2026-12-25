package app.lexo.application.port.out;

import app.lexo.domain.EmailAddress;
import java.util.OptionalLong;

public interface TotpPort {

    String generateSecret();

    OptionalLong matchingStep(String secret, String code);

    String otpauthUri(String secret, EmailAddress account);
}
