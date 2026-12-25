package app.lexo.application.service;

import app.lexo.application.port.in.SendDeadlineRemindersUseCase;
import app.lexo.application.port.out.DeadlineReminder;
import app.lexo.application.port.out.LoadCasesByIdsPort;
import app.lexo.application.port.out.LoadDeadlinesToRemindPort;
import app.lexo.application.port.out.LoadUserContactPort;
import app.lexo.application.port.out.MarkDeadlineNotifiedPort;
import app.lexo.application.port.out.OncePerWindowPort;
import app.lexo.application.port.out.SendReminderPort;
import app.lexo.application.port.out.UserContact;
import app.lexo.domain.Case;
import app.lexo.domain.CaseId;
import app.lexo.domain.Deadline;
import app.lexo.domain.OrganizationId;
import app.lexo.domain.UserId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
class SendDeadlineRemindersService implements SendDeadlineRemindersUseCase {

    private static final Logger log = LoggerFactory.getLogger(SendDeadlineRemindersService.class);
    private static final String CLAIM_KEY = "lock:cron:notify-deadlines";
    private static final Duration CLAIM_WINDOW = Duration.ofMinutes(5);
    private static final Duration WINDOW = Duration.ofDays(3);

    private final OncePerWindowPort oncePerWindowPort;
    private final LoadDeadlinesToRemindPort loadDeadlinesPort;
    private final LoadCasesByIdsPort loadCasesPort;
    private final LoadUserContactPort loadContactPort;
    private final SendReminderPort sendReminderPort;
    private final MarkDeadlineNotifiedPort markNotifiedPort;
    private final TransactionOperations transaction;
    private final Clock clock;

    SendDeadlineRemindersService(OncePerWindowPort oncePerWindowPort, LoadDeadlinesToRemindPort loadDeadlinesPort,
                                 LoadCasesByIdsPort loadCasesPort, LoadUserContactPort loadContactPort,
                                 SendReminderPort sendReminderPort, MarkDeadlineNotifiedPort markNotifiedPort,
                                 TransactionOperations transaction, Clock clock) {
        this.oncePerWindowPort = oncePerWindowPort;
        this.loadDeadlinesPort = loadDeadlinesPort;
        this.loadCasesPort = loadCasesPort;
        this.loadContactPort = loadContactPort;
        this.sendReminderPort = sendReminderPort;
        this.markNotifiedPort = markNotifiedPort;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public int sendReminders() {
        if (!oncePerWindowPort.tryClaim(CLAIM_KEY, CLAIM_WINDOW)) {
            log.info("[cron] deadline reminders are already running in another instance, skipping");
            return 0;
        }
        Instant now = clock.instant();
        List<Deadline> due = loadDeadlinesPort.pendingNotNotifiedBetween(now, now.plus(WINDOW));
        if (due.isEmpty()) {
            log.info("[cron] deadline reminders: no pending deadline in the window");
            return 0;
        }
        Map<CaseId, Case> casesById = loadCasesPort
                .byIds(due.stream().map(deadline -> deadline.data().caseId()).distinct().toList()).stream()
                .collect(Collectors.toMap(Case::id, value -> value));
        Map<ContactKey, Optional<UserContact>> contacts = new HashMap<>();
        int notified = 0;
        for (Deadline deadline : due) {
            try {
                if (reminderOf(deadline, casesById.get(deadline.data().caseId()), contacts)
                        .filter(reminder -> markAndSend(deadline, reminder, now)).isPresent()) {
                    notified++;
                }
            } catch (RuntimeException e) {
                log.error("[cron] reminder of deadline {} failed, continuing with the others",
                        deadline.id().value(), e);
            }
        }
        log.info("[cron] deadline reminders: {} sent, {} skipped", notified, due.size() - notified);
        return notified;
    }

    private boolean markAndSend(Deadline deadline, DeadlineReminder reminder, Instant now) {
        return Boolean.TRUE.equals(transaction.execute(status -> {
            if (!markNotifiedPort.markNotified(deadline, now)) {
                log.info("[cron] deadline {} changed during the run, skipping", deadline.id().value());
                return false;
            }
            if (!sendReminderPort.send(reminder)) {
                log.warn("[cron] reminder of deadline \"{}\" could not be queued, it will be retried on the next run",
                        deadline.data().title());
                status.setRollbackOnly();
                return false;
            }
            return true;
        }));
    }

    private Optional<DeadlineReminder> reminderOf(Deadline deadline, Case value,
                                                  Map<ContactKey, Optional<UserContact>> contacts) {
        UserId responsible = value == null ? null : value.data().responsibleId();
        if (responsible == null) {
            log.warn("[cron] deadline \"{}\" (case {}) has no responsible, skipping",
                    deadline.data().title(), deadline.data().caseId().value());
            return Optional.empty();
        }
        UserContact contact = contacts
                .computeIfAbsent(new ContactKey(deadline.organizationId(), responsible),
                        key -> loadContactPort.byId(key.organizationId(), key.userId()))
                .orElse(null);
        if (contact == null || contact.email() == null || contact.email().isBlank()) {
            log.warn("[cron] responsible {} of deadline \"{}\" not found or without e-mail, skipping",
                    responsible.value(), deadline.data().title());
            return Optional.empty();
        }
        return Optional.of(new DeadlineReminder(contact.name(), contact.email(),
                deadline.data().title(), deadline.data().date()));
    }

    private record ContactKey(OrganizationId organizationId, UserId userId) {
    }
}
