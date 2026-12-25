package app.lexo.adapter.out.totp;

import app.lexo.domain.EmailAddress;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("TotpLibraryAdapter")
class TotpLibraryAdapterTest {

    private final TotpLibraryAdapter adapter = new TotpLibraryAdapter();

    private String currentCode(String secret) throws Exception {
        return new DefaultCodeGenerator().generate(secret, Math.floorDiv(new SystemTimeProvider().getTime(), 30L));
    }

    @Test
    @DisplayName("a generated secret is a 32 character base32 string")
    void generatesASecret() {
        assertThat(adapter.generateSecret()).matches("[A-Z2-7]{32}");
    }

    @Test
    @DisplayName("the current code is accepted, even with surrounding spaces")
    void acceptsTheCurrentCode() throws Exception {
        String secret = adapter.generateSecret();

        assertThat(adapter.matchingStep(secret, currentCode(secret))).isPresent();
        assertThat(adapter.matchingStep(secret, "  " + currentCode(secret) + " ")).isPresent();
    }

    @Test
    @DisplayName("tells which step a code belongs to, accepting one step before and one after")
    void tellsTheStep() throws Exception {
        String secret = adapter.generateSecret();
        long current = Math.floorDiv(new SystemTimeProvider().getTime(), 30L);
        DefaultCodeGenerator generator = new DefaultCodeGenerator();

        assertThat(adapter.matchingStep(secret, generator.generate(secret, current))).hasValue(current);
        assertThat(adapter.matchingStep(secret, generator.generate(secret, current + 1))).hasValue(current + 1);
        assertThat(adapter.matchingStep(secret, generator.generate(secret, current - 5))).isEmpty();
    }

    @Test
    @DisplayName("a wrong code, a code of another secret and null values are refused")
    void refusesWrongInput() throws Exception {
        String secret = adapter.generateSecret();
        String otherSecret = adapter.generateSecret();

        assertThat(adapter.matchingStep(secret, currentCode(otherSecret))).isEmpty();
        assertThat(adapter.matchingStep(secret, "abc")).isEmpty();
        assertThat(adapter.matchingStep(null, "123456")).isEmpty();
        assertThat(adapter.matchingStep(secret, null)).isEmpty();
    }

    @Test
    @DisplayName("the otpauth link names Lexo as issuer and encodes the account")
    void buildsTheLink() {
        assertThat(adapter.otpauthUri("ABCDEF", new EmailAddress("ana@escritorio.com"))).isEqualTo(
                "otpauth://totp/Lexo%3Aana%40escritorio.com?secret=ABCDEF&issuer=Lexo&algorithm=SHA1&digits=6&period=30");
    }
}
