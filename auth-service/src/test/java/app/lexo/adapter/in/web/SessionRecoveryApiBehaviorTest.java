package app.lexo.adapter.in.web;

import app.lexo.IntegrationTestBase;
import app.lexo.common.email.EmailTask;
import app.lexo.common.email.RabbitConfig;
import app.lexo.domain.TokenSecret;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Second factor, logout and reset links against someone who holds a session, a code or a link")
class SessionRecoveryApiBehaviorTest extends IntegrationTestBase {

    private static final String NEW_PASSWORD = "outra-senha-456";

    private Map<String, Object> userRow(Account account) {
        return jdbc.queryForMap("select * from users where id = ?", account.userId());
    }

    private int liveSessions(Account account) {
        return jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, account.userId());
    }

    private ResultActions logoutWith(String refreshToken) throws Exception {
        return mvc.perform(post("/api/auth/logout").cookie(new Cookie(REFRESH_COOKIE, refreshToken)));
    }

    private void verifyNotice(Account account, String type) {
        verify(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY),
                argThat((Object task) -> task instanceof EmailTask email && type.equals(email.type())
                        && account.email().equals(email.recipient())));
    }

    @Test
    @DisplayName("an active second factor cannot be replaced without turning it off with its code first")
    void activeFactorIsNotReplaced() throws Exception {
        Account account = registerAdmin();
        enableTwoFactor(account);
        Object secret = userRow(account).get("totp_secret");

        postAs(account, "/api/2fa/iniciar", Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("O 2FA já está ativado. Desative com o código atual antes de configurar outro."));

        assertThat(userRow(account).get("totp_pending_secret")).isNull();
        assertThat(userRow(account).get("totp_secret")).isEqualTo(secret);
    }

    @Test
    @DisplayName("the owner is told by e-mail when the second factor is turned on or off")
    void ownerIsTold() throws Exception {
        Account account = registerAdmin();
        String secret = enableTwoFactor(account);
        verifyNotice(account, "2FA_ATIVADO");

        postAs(account, "/api/2fa/desativar", Map.of("code", totpCodeFor(secret))).andExpect(status().isNoContent());
        verifyNotice(account, "2FA_DESATIVADO");
    }

    @Test
    @DisplayName("a code already used to sign in does not sign in again nor turn the second factor off; the next one does")
    void codeWorksOnce() throws Exception {
        Account account = registerAdmin();
        String secret = enableTwoFactor(account);
        String code = totpCodeFor(secret);
        login(account.email(), PASSWORD, code).andExpect(status().isOk());

        login(account.email(), PASSWORD, code).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOTP_INVALID"));
        postAs(account, "/api/2fa/desativar", Map.of("code", code)).andExpect(status().isBadRequest());
        assertThat(userRow(account).get("totp_enabled")).isEqualTo(true);

        postAs(account, "/api/2fa/desativar", Map.of("code", nextTotpCodeFor(secret)))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("one code used by two logins at the same time is accepted once")
    void codeWorksOnceInParallel() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 3; round++) {
                Account account = registerAdmin();
                String code = totpCodeFor(enableTwoFactor(account));
                CyclicBarrier together = new CyclicBarrier(2);
                List<Future<Integer>> uses = Stream.of(1, 2).map(use -> pool.submit(() -> {
                    together.await(20, TimeUnit.SECONDS);
                    return login(account.email(), PASSWORD, code).andReturn().getResponse().getStatus();
                })).toList();

                assertThat(List.of(uses.get(0).get(20, TimeUnit.SECONDS), uses.get(1).get(20, TimeUnit.SECONDS)))
                        .containsExactlyInAnyOrder(200, 401);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("turning the second factor off allows five tries; the sixth is refused even with the right code")
    void disablingIsLimited() throws Exception {
        Account account = registerAdmin();
        String secret = enableTwoFactor(account);
        AtomicLong attempts = new AtomicLong();
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(),
                eq(List.of("ratelimit:two-factor-disable:" + account.userId())), ArgumentMatchers.<Object>any()))
                .thenAnswer(call -> attempts.incrementAndGet());

        for (int i = 0; i < 5; i++) {
            postAs(account, "/api/2fa/desativar", Map.of("code", wrongTotpCode(secret)))
                    .andExpect(status().isBadRequest());
        }
        postAs(account, "/api/2fa/desativar", Map.of("code", totpCodeFor(secret)))
                .andExpect(status().isTooManyRequests());

        assertThat(userRow(account).get("totp_enabled")).isEqualTo(true);
    }

    @Test
    @DisplayName("signing out with a token that was already used ends the session that continued from it")
    void logoutDetectsReuse() throws Exception {
        Account account = registerAdmin();
        Cookie continued = refreshWith(account.refreshToken()).andReturn().getResponse().getCookie(REFRESH_COOKIE);

        logoutWith(account.refreshToken()).andExpect(status().isNoContent());

        assertThat(liveSessions(account)).isZero();
        refreshWith(continued.getValue()).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a normal sign out ends only its own session")
    void logoutKeepsOtherDevices() throws Exception {
        Account account = registerAdmin();
        login(account.email(), PASSWORD, null).andExpect(status().isOk());

        logoutWith(account.refreshToken()).andExpect(status().isNoContent());

        assertThat(liveSessions(account)).isEqualTo(1);
    }

    @Test
    @DisplayName("sending the sign out twice does not end the other devices")
    void repeatedLogoutIsNotReuse() throws Exception {
        Account account = registerAdmin();
        login(account.email(), PASSWORD, null).andExpect(status().isOk());

        logoutWith(account.refreshToken()).andExpect(status().isNoContent());
        logoutWith(account.refreshToken()).andExpect(status().isNoContent());

        assertThat(liveSessions(account)).isEqualTo(1);
        refreshWith(account.refreshToken()).andExpect(status().isUnauthorized());
        assertThat(liveSessions(account)).isEqualTo(1);
    }

    @Test
    @DisplayName("an old device opened after a password change is refused and does not end the new session")
    void oldDeviceIsNotReuse() throws Exception {
        Account account = registerAdmin();
        String oldDevice = login(account.email(), PASSWORD, null).andReturn().getResponse()
                .getCookie(REFRESH_COOKIE).getValue();
        putAs(account, "/api/conta/senha", Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD,
                "confirmPassword", NEW_PASSWORD)).andExpect(status().isNoContent());
        login(account.email(), NEW_PASSWORD, null).andExpect(status().isOk());

        refreshWith(oldDevice).andExpect(status().isUnauthorized());

        assertThat(liveSessions(account)).isEqualTo(1);
    }

    @Test
    @DisplayName("a reset link issued before the password was changed no longer works")
    void passwordChangeCancelsResetLinks() throws Exception {
        Account account = registerAdmin();
        String token = TokenSecret.generate();
        jdbc.update("insert into password_resets (id, user_id, token_hash, expires_at) values (?, ?, ?, ?)",
                UUID.randomUUID().toString(), account.userId(), TokenSecret.hash(token),
                Timestamp.from(Instant.now().plusSeconds(3600)));

        putAs(account, "/api/conta/senha", Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD,
                "confirmPassword", NEW_PASSWORD)).andExpect(status().isNoContent());

        postPublic("/api/auth/senha/redefinir", Map.of("token", token, "password", "senha-do-link-789",
                "confirmPassword", "senha-do-link-789")).andExpect(status().isBadRequest());
        login(account.email(), NEW_PASSWORD, null).andExpect(status().isOk());
    }
}
