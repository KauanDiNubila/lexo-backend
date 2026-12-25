package app.lexo.application.port.out;

import app.lexo.domain.Deadline;

import java.time.Instant;

public interface MarkDeadlineNotifiedPort {

    void markNotified(Deadline deadline, Instant now);
}
