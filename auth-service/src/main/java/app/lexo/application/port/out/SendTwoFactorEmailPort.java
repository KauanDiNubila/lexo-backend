package app.lexo.application.port.out;

public interface SendTwoFactorEmailPort {

    void sendChangedNotice(TwoFactorChangedEmail email);
}
