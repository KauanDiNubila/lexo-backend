package app.lexo.application.port.out;

import app.lexo.domain.RefreshToken;
import app.lexo.domain.UserId;

import java.util.Optional;

public interface LoadRefreshTokenPort {

    Optional<RefreshToken> byHash(String tokenHash);

    Optional<UserId> ownerOf(String tokenHash);
}
