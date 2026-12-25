package app.lexo.application.port.out;

import app.lexo.domain.Deadline;

import java.time.Instant;

public interface MarkDeadlineNotifiedPort {

    boolean markNotified(Deadline deadline, Instant now);
}
