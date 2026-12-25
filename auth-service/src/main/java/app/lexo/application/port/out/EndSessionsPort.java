package app.lexo.application.port.out;

import app.lexo.domain.RefreshToken;
import app.lexo.domain.UserId;

public interface EndSessionsPort {

    void end(RefreshToken token);

    int endAllOf(UserId userId);
}
