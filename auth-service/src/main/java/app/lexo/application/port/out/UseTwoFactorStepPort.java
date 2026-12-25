package app.lexo.application.port.out;

import app.lexo.domain.UserId;

public interface UseTwoFactorStepPort {

    boolean use(UserId userId, long step);
}
