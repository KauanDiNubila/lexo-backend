package app.lexo.application.port.out;


import java.time.Instant;

public interface MarkDeadlineNotifiedPort {

    boolean markNotified(DueDeadline deadline, Instant now);
}
