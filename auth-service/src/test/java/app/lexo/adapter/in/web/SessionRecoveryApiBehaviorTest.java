package app.lexo.adapter.in.web;

import app.lexo.IntegrationTestBase;
import app.lexo.common.email.EmailTask;
import app.lexo.common.email.RabbitConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.Map;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Second factor, logout and reset links against someone who holds a session, a code or a link")
class SessionRecoveryApiBehaviorTest extends IntegrationTestBase {

    private Map<String, Object> userRow(Account account) {
        return jdbc.queryForMap("select * from users where id = ?", account.userId());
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
}
