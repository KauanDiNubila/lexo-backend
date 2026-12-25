package app.lexo.adapter.out.mail;

import app.lexo.application.port.in.SendEmailUseCase.SendEmailCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SMTP server that does not offer STARTTLS")
class SmtpStartTlsTest {

    private static final SendEmailCommand EMAIL =
            new SendEmailCommand("CONVITE", "ana@cliente.com", "Convite", "secret-link");

    private ApplicationContextRunner service(ServerSocket server) {
        return new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
                .withPropertyValues("LEXO_SMTP_HOST=127.0.0.1", "LEXO_SMTP_PORT=" + server.getLocalPort());
    }

    @Test
    @DisplayName("with STARTTLS on, neither the password nor the message is sent in clear text")
    void refusesClearText() throws IOException {
        List<String> received = new CopyOnWriteArrayList<>();
        try (ServerSocket server = clearTextServer(received)) {
            service(server).withPropertyValues("LEXO_SMTP_STARTTLS=true", "LEXO_SMTP_AUTH=true",
                    "LEXO_SMTP_USER=lexo", "LEXO_SMTP_PASSWORD=dummy").run(context -> {
                SmtpMailAdapter adapter = new SmtpMailAdapter(context.getBean(JavaMailSender.class), "from@lexo.app");

                assertThatThrownBy(() -> adapter.send(EMAIL)).isInstanceOf(MailException.class)
                        .hasStackTraceContaining("STARTTLS is required");
            });
        }
        assertThat(received).anyMatch(line -> line.startsWith("EHLO"))
                .noneMatch(line -> line.startsWith("AUTH") || line.startsWith("MAIL") || line.contains("secret-link"));
    }

    @Test
    @DisplayName("with STARTTLS off, as in development, the message is delivered")
    void developmentStillSends() throws IOException {
        List<String> received = new CopyOnWriteArrayList<>();
        try (ServerSocket server = clearTextServer(received)) {
            service(server).run(context ->
                    new SmtpMailAdapter(context.getBean(JavaMailSender.class), "from@lexo.app").send(EMAIL));
        }
        assertThat(received).contains("secret-link");
    }

    private static ServerSocket clearTextServer(List<String> received) throws IOException {
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            try (Socket socket = server.accept();
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))) {
                OutputStream out = socket.getOutputStream();
                reply(out, "220 test");
                boolean body = false;
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    received.add(line);
                    if (body) {
                        body = !".".equals(line);
                        if (!body) {
                            reply(out, "250 ok");
                        }
                    } else if (line.startsWith("EHLO")) {
                        reply(out, "250-test\r\n250 AUTH PLAIN");
                    } else if (line.startsWith("AUTH")) {
                        reply(out, "235 ok");
                    } else if (line.equals("DATA")) {
                        body = true;
                        reply(out, "354 go");
                    } else if (line.equals("QUIT")) {
                        reply(out, "221 bye");
                    } else {
                        reply(out, "250 ok");
                    }
                }
            } catch (IOException closed) {
                received.add("connection ended: " + closed.getMessage());
            }
        });
        return server;
    }

    private static void reply(OutputStream out, String line) throws IOException {
        out.write((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }
}
