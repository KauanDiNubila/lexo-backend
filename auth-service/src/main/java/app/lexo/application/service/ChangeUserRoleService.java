package app.lexo.application.service;

import app.lexo.application.port.in.ChangeUserRoleCommand;
import app.lexo.application.port.in.ChangeUserRoleUseCase;
import app.lexo.application.port.out.AccountEvent;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveUserPort;
import app.lexo.common.error.InvalidDataException;
import app.lexo.domain.User;
import app.lexo.domain.UserNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class ChangeUserRoleService implements ChangeUserRoleUseCase {

    private final LockUserPort lockUserPort;
    private final SaveUserPort saveUserPort;
    private final SessionTerminator sessions;
    private final PublishEventPort publishEventPort;

    ChangeUserRoleService(LockUserPort lockUserPort, SaveUserPort saveUserPort, SessionTerminator sessions,
                          PublishEventPort publishEventPort) {
        this.lockUserPort = lockUserPort;
        this.saveUserPort = saveUserPort;
        this.sessions = sessions;
        this.publishEventPort = publishEventPort;
    }

    @Override
    public void changeRole(ChangeUserRoleCommand command) {
        if (command.targetId().equals(command.actor().userId())) {
            throw new InvalidDataException("Você não pode alterar seu próprio papel");
        }
        User user = lockUserPort.lockInOrganization(command.organizationId(), command.targetId())
                .orElseThrow(UserNotFoundException::new);
        user.changeRole(command.role());
        saveUserPort.save(user);
        sessions.endAllOf(command.targetId());
        publishEventPort.publish(AccountEvent.roleChanged(command.organizationId(), command.actor(), user));
    }
}
