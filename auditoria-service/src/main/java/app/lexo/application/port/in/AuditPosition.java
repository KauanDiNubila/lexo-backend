package app.lexo.application.port.in;

import app.lexo.common.error.InvalidDataException;

import java.time.Instant;

public record AuditPosition(Instant until, String beforeId) {

    private static final Instant NO_LIMIT = Instant.parse("9999-12-31T23:59:59Z");

    public AuditPosition {
        if (until == null && beforeId != null) {
            throw new InvalidDataException("Informe a data do último registro junto com o id");
        }
        until = until == null ? NO_LIMIT : until;
    }

    public static AuditPosition newest() {
        return new AuditPosition(null, null);
    }
}
