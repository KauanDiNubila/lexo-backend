package app.lexo.application.port.out;


import java.time.Instant;
import java.util.List;

public interface LoadDeadlinesToRemindPort {

    List<DueDeadline> pendingNotNotifiedBetween(Instant from, Instant to);
}
