package app.lexo.controller;

import app.lexo.IntegrationTestBase;
import app.lexo.common.email.RabbitConfig;
import app.lexo.common.email.EmailTask;
import app.lexo.common.user.InternalUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Deadline reminders (integration)")
class DeadlineReminderBehaviorTest extends IntegrationTestBase {

    private static final String CRON_URL = "/internal/cron/notify-deadlines";

    private ValueOperations<String, String> values;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void windowIsFree() {
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
    }

    private int runReminders() throws Exception {
        return bodyOf(mvc.perform(post(CRON_URL).header("X-Internal-Key", INTERNAL_KEY))
                .andExpect(status().isOk()))
                .get("sent").asInt();
    }

    private String caseWithResponsible(Identity id, String responsibleId, String number) throws Exception {
        Map<String, Object> data = new HashMap<>(caseData(newId(), number));
        if (responsibleId != null) {
            data.put("responsavelId", responsibleId);
        }
        return idOf(postAs(id, "/api/processos", data).andExpect(status().isCreated()));
    }

    private void responsibleWithEmail(String responsibleId, String email) {
        when(userService.findUser(eq(responsibleId), anyString()))
                .thenReturn(new InternalUser(responsibleId, "Ana Lawyer", email));
    }

    private void verifyEmails(String address, int times) {
        verify(rabbit, times(times)).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY),
                argThat((Object task) -> task instanceof EmailTask email && address.equals(email.recipient())));
    }

    private boolean wasNotified(String deadlineId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select notified_at is not null from deadlines where id = ?", Boolean.class, deadlineId));
    }

    @Test
    @DisplayName("notifies the responsible of pending deadlines in the next 3 days, once")
    void notifiesOnce() throws Exception {
        Identity id = Identity.create();
        String responsibleId = newId();
        String address = UUID.randomUUID() + "@firm.com";
        responsibleWithEmail(responsibleId, address);
        String caseId = caseWithResponsible(id, responsibleId, "NT-001");
        String inside = createDeadline(id, caseId, "PRAZO", Duration.ofDays(1));
        String far = createDeadline(id, caseId, "PRAZO", Duration.ofDays(10));
        String past = createDeadline(id, caseId, "PRAZO", Duration.ofDays(-1));
        String completed = createDeadline(id, caseId, "PRAZO", Duration.ofDays(2));
        toggleStatus(id, completed, true).andExpect(status().isOk());

        assertThat(runReminders()).isEqualTo(1);

        verifyEmails(address, 1);
        verify(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY),
                argThat((Object task) -> task instanceof EmailTask email
                        && "LEMBRETE_PRAZO".equals(email.type()) && email.subject().startsWith("Prazo próximo: ")));
        assertThat(wasNotified(inside)).isTrue();
        assertThat(wasNotified(far)).isFalse();
        assertThat(wasNotified(past)).isFalse();
        assertThat(wasNotified(completed)).isFalse();

        assertThat(runReminders()).isZero();

        verifyEmails(address, 1);
    }

    @Test
    @DisplayName("skips a deadline without responsible and a responsible without e-mail, without marking them")
    void skipsWithoutRecipient() throws Exception {
        Identity id = Identity.create();
        String withoutEmail = newId();
        responsibleWithEmail(withoutEmail, "");
        String caseWithoutResponsible = caseWithResponsible(id, null, "NT-002");
        String caseWithoutEmail = caseWithResponsible(id, withoutEmail, "NT-003");
        String deadlineA = createDeadline(id, caseWithoutResponsible, "PRAZO", Duration.ofDays(1));
        String deadlineB = createDeadline(id, caseWithoutEmail, "PRAZO", Duration.ofDays(1));

        assertThat(runReminders()).isZero();

        verifyEmails("", 0);
        assertThat(wasNotified(deadlineA)).isFalse();
        assertThat(wasNotified(deadlineB)).isFalse();
    }

    @Test
    @DisplayName("with the window already claimed by another run, does nothing")
    void windowAlreadyClaimed() throws Exception {
        Identity id = Identity.create();
        String responsibleId = newId();
        responsibleWithEmail(responsibleId, UUID.randomUUID() + "@firm.com");
        String caseId = caseWithResponsible(id, responsibleId, "NT-004");
        String deadlineId = createDeadline(id, caseId, "PRAZO", Duration.ofDays(1));
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        assertThat(runReminders()).isZero();

        verifyNoInteractions(rabbit);
        verify(userService, never()).findUser(anyString(), anyString());
        assertThat(wasNotified(deadlineId)).isFalse();
    }

    @Test
    @DisplayName("when the queue is down the deadline stays pending and is reminded once the queue is back")
    void queueDownKeepsDeadlinePending() throws Exception {
        Identity id = Identity.create();
        String responsibleId = newId();
        responsibleWithEmail(responsibleId, UUID.randomUUID() + "@firm.com");
        String caseId = caseWithResponsible(id, responsibleId, "NT-005");
        String deadlineId = createDeadline(id, caseId, "PRAZO", Duration.ofDays(1));
        doThrow(new RuntimeException("queue down")).when(rabbit)
                .convertAndSend(anyString(), anyString(), any(Object.class));

        assertThat(runReminders()).isZero();
        assertThat(wasNotified(deadlineId)).isFalse();

        reset(rabbit);
        assertThat(runReminders()).isEqualTo(1);
        assertThat(wasNotified(deadlineId)).isTrue();
    }

    @Test
    @DisplayName("moving a notified deadline to a new date re-arms its reminder")
    void rescheduledDeadlineIsRemindedAgain() throws Exception {
        Identity id = Identity.create();
        String responsibleId = newId();
        String address = UUID.randomUUID() + "@firm.com";
        responsibleWithEmail(responsibleId, address);
        String caseId = caseWithResponsible(id, responsibleId, "NT-006");
        String deadlineId = createDeadline(id, caseId, "PRAZO", Duration.ofDays(1));
        assertThat(runReminders()).isEqualTo(1);
        assertThat(runReminders()).isZero();

        putAs(id, "/api/agenda/" + deadlineId, Map.of("caseId", caseId, "title", "Respond", "type", "PRAZO",
                "date", Instant.now().plus(Duration.ofDays(2)).toString())).andExpect(status().isOk());

        assertThat(wasNotified(deadlineId)).isFalse();
        assertThat(runReminders()).isEqualTo(1);
        verifyEmails(address, 2);
    }

    private void onFirstReminder(Callable<ResultActions> action, int expectedStatus) {
        AtomicBoolean first = new AtomicBoolean(true);
        doAnswer(call -> {
            if (first.compareAndSet(true, false)) {
                int result = CompletableFuture.supplyAsync(() -> {
                    try {
                        return action.call().andReturn().getResponse().getStatus();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }).get(20, TimeUnit.SECONDS);
                assertThat(result).isEqualTo(expectedStatus);
            }
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    private String deadlineRemindedTo(Identity id, String address, String number) throws Exception {
        String responsibleId = newId();
        responsibleWithEmail(responsibleId, address);
        return createDeadline(id, caseWithResponsible(id, responsibleId, number), "PRAZO", Duration.ofDays(1));
    }

    @Test
    @DisplayName("a deadline deleted during the run does not cancel or repeat the reminders of other organizations")
    void deletedDuringTheRun() throws Exception {
        String firstAddress = UUID.randomUUID() + "@firm.com";
        String lastAddress = UUID.randomUUID() + "@firm.com";
        Identity other = Identity.create();
        String first = deadlineRemindedTo(Identity.create(), firstAddress, "NT-007");
        String deletedAddress = UUID.randomUUID() + "@firm.com";
        String deleted = deadlineRemindedTo(other, deletedAddress, "NT-008");
        String last = deadlineRemindedTo(Identity.create(), lastAddress, "NT-009");
        onFirstReminder(() -> deleteAs(other, "/api/agenda/" + deleted), 204);

        runReminders();
        runReminders();

        verifyEmails(firstAddress, 1);
        verifyEmails(lastAddress, 1);
        verifyEmails(deletedAddress, 0);
        assertThat(wasNotified(first)).isTrue();
        assertThat(wasNotified(last)).isTrue();
    }

    @Test
    @DisplayName("a deadline moved to a new date during the run keeps the new date and is reminded on the next run")
    void rescheduledDuringTheRun() throws Exception {
        deadlineRemindedTo(Identity.create(), UUID.randomUUID() + "@firm.com", "NT-010");
        Identity id = Identity.create();
        String address = UUID.randomUUID() + "@firm.com";
        String responsibleId = newId();
        responsibleWithEmail(responsibleId, address);
        String caseId = caseWithResponsible(id, responsibleId, "NT-011");
        String deadlineId = createDeadline(id, caseId, "PRAZO", Duration.ofDays(1));
        Instant newDate = Instant.now().plus(Duration.ofDays(2)).truncatedTo(ChronoUnit.SECONDS);
        onFirstReminder(() -> putAs(id, "/api/agenda/" + deadlineId, Map.of("caseId", caseId, "title", "Moved",
                "type", "PRAZO", "date", newDate.toString())), 200);

        runReminders();

        assertThat(jdbc.queryForObject("select date from deadlines where id = ?", Timestamp.class, deadlineId)
                .toInstant()).isEqualTo(newDate);
        assertThat(wasNotified(deadlineId)).isFalse();
        verifyEmails(address, 0);
        runReminders();
        verifyEmails(address, 1);
        assertThat(wasNotified(deadlineId)).isTrue();
    }

    @Test
    @DisplayName("the cron route requires the internal key")
    void cronRouteRequiresKey() throws Exception {
        mvc.perform(post(CRON_URL)).andExpect(status().isForbidden());
        mvc.perform(post(CRON_URL).header("X-Internal-Key", "chave-errada")).andExpect(status().isForbidden());
        mvc.perform(post(CRON_URL).header("X-Internal-Key", INTERNAL_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.sent").value(0));
    }
}
