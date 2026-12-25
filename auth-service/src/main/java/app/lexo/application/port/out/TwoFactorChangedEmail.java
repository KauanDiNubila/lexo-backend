package app.lexo.application.port.out;

import app.lexo.domain.EmailAddress;

public record TwoFactorChangedEmail(EmailAddress to, String name, boolean enabled) {
}
