package app.lexo.controller;

import app.lexo.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Free texts have a maximum size")
class TextLimitBehaviorTest extends IntegrationTestBase {

    private static final String LARGEST = "a".repeat(10_000);

    private Map<String, Object> with(Map<String, Object> body, String description) {
        Map<String, Object> copy = new HashMap<>(body);
        copy.put("description", description);
        return copy;
    }

    private void accepts10000AndRefusesMore(Identity id, String url, Map<String, Object> body, Map<String, Object> next)
            throws Exception {
        postAs(id, url, with(body, LARGEST)).andExpect(status().isCreated());
        postAs(id, url, with(next, LARGEST + "a"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.error", containsString("no máximo 10000 caracteres")));
    }

    @Test
    @DisplayName("case, deadline and movement descriptions accept up to 10000 characters")
    void descriptions() throws Exception {
        Identity id = Identity.create();
        String caseId = createCase(id, newId(), "TX-1");
        Map<String, Object> deadline = Map.of("caseId", caseId, "title", "t", "type", "PRAZO", "date",
                Instant.now().toString());
        Map<String, Object> movement = Map.of("title", "t", "date", Instant.now().toString());

        accepts10000AndRefusesMore(id, "/api/processos", caseData(newId(), "TX-2"), caseData(newId(), "TX-3"));
        accepts10000AndRefusesMore(id, "/api/agenda", deadline, deadline);
        accepts10000AndRefusesMore(id, "/api/processos/" + caseId + "/andamentos", movement, movement);
    }
}
