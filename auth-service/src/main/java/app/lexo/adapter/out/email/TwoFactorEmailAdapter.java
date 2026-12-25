package app.lexo.adapter.out.email;

import app.lexo.application.port.out.SendTwoFactorEmailPort;
import app.lexo.application.port.out.TwoFactorChangedEmail;
import app.lexo.common.email.EmailPublisher;
import app.lexo.common.email.EmailTask;
import org.springframework.stereotype.Component;

@Component
class TwoFactorEmailAdapter implements SendTwoFactorEmailPort {

    private final EmailPublisher queue;

    TwoFactorEmailAdapter(EmailPublisher queue) {
        this.queue = queue;
    }

    @Override
    public void sendChangedNotice(TwoFactorChangedEmail email) {
        String change = email.enabled() ? "ativada" : "desativada";
        queue.enqueue(new EmailTask(email.enabled() ? "2FA_ATIVADO" : "2FA_DESATIVADO", email.to().value(),
                "Verificação em dois fatores " + change + " no Lexo",
                "Olá " + email.name() + ", a verificação em dois fatores da sua conta no Lexo foi " + change
                        + ". Se não foi você, troque a sua senha e avise o administrador do escritório."));
    }
}
