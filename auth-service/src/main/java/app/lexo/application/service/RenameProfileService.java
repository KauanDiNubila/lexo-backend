package app.lexo.application.service;

import app.lexo.application.port.in.ProfileInfo;
import app.lexo.application.port.in.RenameProfileCommand;
import app.lexo.application.port.in.RenameProfileUseCase;
import app.lexo.application.port.out.AccountEvent;
import app.lexo.application.port.out.LockUserPort;
import app.lexo.application.port.out.PublishEventPort;
import app.lexo.application.port.out.SaveUserPort;
import app.lexo.domain.User;
import app.lexo.domain.UserNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class RenameProfileService implements RenameProfileUseCase {

    private final LockUserPort lockUserPort;
    private final SaveUserPort saveUserPort;
    private final PublishEventPort publishEventPort;

    RenameProfileService(LockUserPort lockUserPort, SaveUserPort saveUserPort,
                         PublishEventPort publishEventPort) {
        this.lockUserPort = lockUserPort;
        this.saveUserPort = saveUserPort;
        this.publishEventPort = publishEventPort;
    }

    @Override
    public ProfileInfo rename(RenameProfileCommand command) {
        User user = lockUserPort.lockInOrganization(command.organizationId(), command.userId())
                .orElseThrow(UserNotFoundException::new);
        String oldName = user.name();
        user.rename(command.name());
        User saved = saveUserPort.save(user);
        if (!saved.name().equals(oldName)) {
            publishEventPort.publish(AccountEvent.nameChanged(saved, oldName));
        }
        return ProfileInfo.of(saved);
    }
}
