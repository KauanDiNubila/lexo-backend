package app.lexo.adapter.out.totp;

import app.lexo.application.port.out.TotpPort;
import app.lexo.domain.EmailAddress;
import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.exceptions.CodeGenerationException;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.secret.SecretGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import dev.samstevens.totp.time.TimeProvider;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.OptionalLong;
import java.util.stream.LongStream;

@Component
class TotpLibraryAdapter implements TotpPort {

    private static final String ISSUER = "Lexo";
    private static final int STEP_SECONDS = 30;
    private static final int TOLERATED_STEPS = 1;

    private final SecretGenerator secretGenerator = new DefaultSecretGenerator();
    private final CodeGenerator codeGenerator = new DefaultCodeGenerator();
    private final TimeProvider timeProvider = new SystemTimeProvider();

    @Override
    public String generateSecret() {
        return secretGenerator.generate();
    }

    @Override
    public OptionalLong matchingStep(String secret, String code) {
        if (secret == null || code == null) {
            return OptionalLong.empty();
        }
        long current = Math.floorDiv(timeProvider.getTime(), STEP_SECONDS);
        return LongStream.rangeClosed(current - TOLERATED_STEPS, current + TOLERATED_STEPS)
                .filter(step -> matches(secret, step, code.trim()))
                .max();
    }

    private boolean matches(String secret, long step, String code) {
        try {
            return MessageDigest.isEqual(codeGenerator.generate(secret, step).getBytes(StandardCharsets.UTF_8),
                    code.getBytes(StandardCharsets.UTF_8));
        } catch (CodeGenerationException e) {
            throw new IllegalStateException("The stored second factor secret cannot generate codes", e);
        }
    }

    @Override
    public String otpauthUri(String secret, EmailAddress account) {
        String label = URLEncoder.encode(ISSUER + ":" + account.value(), StandardCharsets.UTF_8);
        String issuer = URLEncoder.encode(ISSUER, StandardCharsets.UTF_8);
        return "otpauth://totp/" + label
                + "?secret=" + secret
                + "&issuer=" + issuer
                + "&algorithm=SHA1&digits=6&period=30";
    }
}
