package app.lexo.adapter.out.persistence;

import java.time.Instant;

interface DueDeadlineRow {

    String getId();

    String getOrganizationId();

    String getCaseId();

    String getTitle();

    Instant getDate();
}
