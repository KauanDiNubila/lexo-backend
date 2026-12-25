package app.lexo.application.service;

import app.lexo.application.port.in.ProfileInfo;
import app.lexo.application.port.in.RenameProfileCommand;
import app.lexo.application.port.in.RenameProfileUseCase;
import app.lexo.application.port.out.LockUserPort;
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

    RenameProfileService(LockUserPort lockUserPort, SaveUserPort saveUserPort) {
        this.lockUserPort = lockUserPort;
        this.saveUserPort = saveUserPort;
    }

    @Override
    public ProfileInfo rename(RenameProfileCommand command) {
        User user = lockUserPort.lockInOrganization(command.organizationId(), command.userId())
                .orElseThrow(UserNotFoundException::new);
        user.rename(command.name());
        return ProfileInfo.of(saveUserPort.save(user));
    }
}
