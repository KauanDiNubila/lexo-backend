package app.lexo.application.port.out;

import app.lexo.domain.PasswordReset;
import app.lexo.domain.UserId;

import java.util.Optional;

public interface LoadPasswordResetPort {

    Optional<PasswordReset> byTokenHash(String tokenHash);

    Optional<UserId> ownerByTokenHash(String tokenHash);
}
