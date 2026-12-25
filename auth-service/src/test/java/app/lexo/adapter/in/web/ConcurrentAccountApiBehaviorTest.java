package app.lexo.adapter.in.web;

import app.lexo.IntegrationTestBase;
import app.lexo.application.port.out.IssueAccessTokenPort;
import app.lexo.application.port.out.PasswordHasher;
import app.lexo.application.port.out.SaveUserPort;
import app.lexo.domain.TokenSecret;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@DisplayName("Account changes that overlap in time")
class ConcurrentAccountApiBehaviorTest extends IntegrationTestBase {

    private static final String NEW_PASSWORD = "outra-senha-456";
    private static final long LIMIT_SECONDS = 20;

    @MockitoSpyBean
    private SaveUserPort saveUser;

    @MockitoSpyBean
    private PasswordHasher passwordHasher;

    @MockitoSpyBean
    private IssueAccessTokenPort accessTokens;

    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final AtomicBoolean pauseNext = new AtomicBoolean(true);
    private final CountDownLatch paused = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);

    @BeforeEach
    void attemptsAreCounted() {
        when(redisValues.increment(anyString())).thenReturn(1L);
    }

    @AfterEach
    void stop() {
        resume.countDown();
        pool.shutdownNow();
    }

    private void pauseOnce() throws InterruptedException {
        if (pauseNext.compareAndSet(true, false)) {
            paused.countDown();
            assertThat(resume.await(LIMIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }
    }

    private Object pauseBefore(InvocationOnMock call) throws Throwable {
        pauseOnce();
        return call.callRealMethod();
    }

    private Object pauseAfter(InvocationOnMock call) throws Throwable {
        Object result = call.callRealMethod();
        pauseOnce();
        return result;
    }

    private MockHttpServletResponse whilePaused(Callable<MockHttpServletResponse> first,
                                                Callable<MockHttpServletResponse> second) throws Exception {
        Future<MockHttpServletResponse> firstResult = pool.submit(first);
        assertThat(paused.await(LIMIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        Future<MockHttpServletResponse> secondResult = pool.submit(second);
        try {
            secondResult.get(1, TimeUnit.SECONDS);
        } catch (TimeoutException waitingForTheLock) {
            assertThat(secondResult).isNotDone();
        }
        resume.countDown();
        assertThat(secondResult.get(LIMIT_SECONDS, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
        return firstResult.get(LIMIT_SECONDS, TimeUnit.SECONDS);
    }

    private MockHttpServletResponse rename(Account account) throws Exception {
        return putAs(account, "/api/perfil", Map.of("name", "Novo Nome")).andReturn().getResponse();
    }

    private MockHttpServletResponse changePassword(Account account) throws Exception {
        return putAs(account, "/api/conta/senha", Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD,
                "confirmPassword", NEW_PASSWORD)).andReturn().getResponse();
    }

    private MockHttpServletResponse demote(Account admin, Account member) throws Exception {
        return patchAs(admin, "/api/usuarios/papel", Map.of("userId", member.userId(), "role", "SECRETARIA"))
                .andReturn().getResponse();
    }

    private MockHttpServletResponse signIn(Account account) throws Exception {
        return login(account.email(), PASSWORD, null).andReturn().getResponse();
    }

    private MockHttpServletResponse renew(String refreshToken) throws Exception {
        return refreshWith(refreshToken).andReturn().getResponse();
    }

    private static String refreshTokenOf(MockHttpServletResponse response) {
        Cookie cookie = response.getCookie(REFRESH_COOKIE);
        assertThat(cookie).isNotNull();
        return cookie.getValue();
    }

    private int liveSessions(Account account) {
        return jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, account.userId());
    }

    private Object userColumn(Account account, String column) {
        return jdbc.queryForMap("select * from users where id = ?", account.userId()).get(column);
    }

    @Test
    @DisplayName("a rename in progress does not restore the role that was just lowered")
    void renameKeepsTheNewRole() throws Exception {
        Account admin = registerAdmin();
        Account member = insertMember(admin, "ADMIN");
        doAnswer(this::pauseBefore).when(saveUser).save(any());

        assertThat(whilePaused(() -> rename(member), () -> demote(admin, member)).getStatus()).isEqualTo(200);

        assertThat(userColumn(member, "role")).isEqualTo("SECRETARIA");
        assertThat(userColumn(member, "name")).isEqualTo("Novo Nome");
    }

    @Test
    @DisplayName("a password change in progress does not restore the role that was just lowered")
    void passwordChangeKeepsTheNewRole() throws Exception {
        Account admin = registerAdmin();
        Account member = insertMember(admin, "ADMIN");
        doAnswer(this::pauseBefore).when(saveUser).save(any());

        assertThat(whilePaused(() -> changePassword(member), () -> demote(admin, member)).getStatus()).isEqualTo(204);

        assertThat(userColumn(member, "role")).isEqualTo("SECRETARIA");
        assertThat(passwordEncoder.matches(NEW_PASSWORD, (String) userColumn(member, "password_hash"))).isTrue();
    }

    @Test
    @DisplayName("a rename in progress does not restore the old password")
    void renameKeepsTheNewPassword() throws Exception {
        Account account = registerAdmin();
        doAnswer(this::pauseBefore).when(saveUser).save(any());

        whilePaused(() -> rename(account), () -> changePassword(account));

        assertThat(passwordEncoder.matches(NEW_PASSWORD, (String) userColumn(account, "password_hash"))).isTrue();
    }

    @Test
    @DisplayName("a rename in progress does not remove the second factor that was just confirmed")
    void renameKeepsTheSecondFactor() throws Exception {
        Account account = registerAdmin();
        String secret = bodyOf(postAs(account, "/api/2fa/iniciar", Map.of())).get("secret").asText();
        doAnswer(this::pauseBefore).when(saveUser).save(any());

        whilePaused(() -> rename(account), () -> postAs(account, "/api/2fa/confirmar",
                Map.of("code", totpCodeFor(secret))).andReturn().getResponse());

        assertThat(userColumn(account, "totp_enabled")).isEqualTo(true);
    }

    @Test
    @DisplayName("a login that checked the old password before it changed is refused")
    void loginWithTheOldPassword() throws Exception {
        Account account = registerAdmin();
        doAnswer(this::pauseAfter).when(passwordHasher).matches(any(), any());

        MockHttpServletResponse login = whilePaused(() -> signIn(account), () -> changePassword(account));

        assertThat(login.getStatus()).isEqualTo(401);
        assertThat(liveSessions(account)).isZero();
    }

    @Test
    @DisplayName("a login that checked only the password before the second factor was enabled is refused")
    void loginBeforeTheSecondFactor() throws Exception {
        Account account = registerAdmin();
        String secret = bodyOf(postAs(account, "/api/2fa/iniciar", Map.of())).get("secret").asText();
        doAnswer(this::pauseAfter).when(passwordHasher).matches(any(), any());

        MockHttpServletResponse login = whilePaused(() -> signIn(account), () -> postAs(account,
                "/api/2fa/confirmar", Map.of("code", totpCodeFor(secret))).andReturn().getResponse());

        assertThat(login.getStatus()).isEqualTo(401);
        assertThat(liveSessions(account)).isZero();
    }

    @Test
    @DisplayName("a login in progress during a demotion gets the new role")
    void loginDuringDemotion() throws Exception {
        Account admin = registerAdmin();
        Account member = insertMember(admin, "ADMIN");
        doAnswer(this::pauseAfter).when(passwordHasher).matches(any(), any());

        MockHttpServletResponse login = whilePaused(() -> signIn(member), () -> demote(admin, member));

        assertThat(login.getStatus()).isEqualTo(200);
        assertThat(json.readTree(login.getContentAsString()).get("user").get("role").asText())
                .isEqualTo("SECRETARIA");
    }

    @Test
    @DisplayName("a login in progress during a removal is refused")
    void loginDuringRemoval() throws Exception {
        Account admin = registerAdmin();
        Account member = insertMember(admin, "ADMIN");
        doAnswer(this::pauseAfter).when(passwordHasher).matches(any(), any());

        MockHttpServletResponse login = whilePaused(() -> signIn(member),
                () -> deleteAs(admin, "/api/usuarios/" + member.userId()).andReturn().getResponse());

        assertThat(login.getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("a session renewed during a password change ends with the others")
    void renewalDuringPasswordChange() throws Exception {
        Account account = registerAdmin();
        doAnswer(this::pauseBefore).when(accessTokens).issue(any());

        MockHttpServletResponse renewal = whilePaused(() -> renew(account.refreshToken()),
                () -> changePassword(account));

        assertThat(liveSessions(account)).isZero();
        assertThat(renew(refreshTokenOf(renewal)).getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("one refresh token used twice at the same time is accepted once and ends every session")
    void sameTokenTwice() throws Exception {
        for (int round = 0; round < 5; round++) {
            Account account = registerAdmin();
            CyclicBarrier together = new CyclicBarrier(2);
            Callable<Integer> use = () -> {
                together.await(LIMIT_SECONDS, TimeUnit.SECONDS);
                return renew(account.refreshToken()).getStatus();
            };
            List<Future<Integer>> uses = Stream.of(use, use).map(pool::submit).toList();

            assertThat(List.of(uses.get(0).get(LIMIT_SECONDS, TimeUnit.SECONDS),
                    uses.get(1).get(LIMIT_SECONDS, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 401);
            assertThat(liveSessions(account)).isZero();
        }
    }

    @Test
    @DisplayName("one reset link used twice at the same time changes the password once")
    void sameResetLinkTwice() throws Exception {
        for (int round = 0; round < 5; round++) {
            Account account = registerAdmin();
            String token = TokenSecret.generate();
            jdbc.update("insert into password_resets (id, user_id, token_hash, expires_at) values (?, ?, ?, ?)",
                    UUID.randomUUID().toString(), account.userId(), TokenSecret.hash(token),
                    Timestamp.from(Instant.now().plusSeconds(3600)));
            CyclicBarrier together = new CyclicBarrier(2);
            List<Future<Integer>> uses = Stream.of("senha-nova-aaa", "senha-nova-bbb").map(password -> pool.submit(() -> {
                together.await(LIMIT_SECONDS, TimeUnit.SECONDS);
                return postPublic("/api/auth/senha/redefinir", Map.of("token", token, "password", password,
                        "confirmPassword", password)).andReturn().getResponse().getStatus();
            })).toList();

            int first = uses.get(0).get(LIMIT_SECONDS, TimeUnit.SECONDS);
            int second = uses.get(1).get(LIMIT_SECONDS, TimeUnit.SECONDS);

            assertThat(List.of(first, second)).containsExactlyInAnyOrder(204, 400);
            assertThat(passwordEncoder.matches(first == 204 ? "senha-nova-aaa" : "senha-nova-bbb",
                    (String) userColumn(account, "password_hash"))).isTrue();
        }
    }
}
