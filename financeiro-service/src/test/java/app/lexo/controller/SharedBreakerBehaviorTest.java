package app.lexo.controller;

import app.lexo.IntegrationTestBase;
import app.lexo.common.reference.ExistsResponse;
import feign.FeignException;
import feign.Request;
import feign.Response;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("One organization cannot open the breaker shared by all (production breaker settings)")
class SharedBreakerBehaviorTest extends IntegrationTestBase {

    private static final int ENOUGH_TO_OPEN = 6;

    private final Instant in30Days = Instant.now().plus(Duration.ofDays(30));

    @Autowired
    private CircuitBreakerRegistry breakers;

    @DynamicPropertySource
    static void productionBreaker(DynamicPropertyRegistry registry) throws IOException {
        Properties production = PropertiesLoaderUtils.loadProperties(
                new FileSystemResource("src/main/resources/application.properties"));
        production.stringPropertyNames().stream()
                .filter(name -> name.startsWith("resilience4j."))
                .forEach(name -> registry.add(name, () -> production.getProperty(name)));
    }

    @BeforeEach
    void closedBreakers() {
        breakers.circuitBreaker("cliente-service").reset();
        breakers.circuitBreaker("processo-service").reset();
    }

    private static FeignException answer(int status) {
        Request request = Request.create(Request.HttpMethod.GET, "/internal", Map.of(), null, null, null);
        return FeignException.errorStatus("call", Response.builder().status(status).request(request).build());
    }

    private Map<String, Object> invoice(String clientId, String caseId) {
        Map<String, Object> body = invoiceData(clientId, "Consulta", "10.00", "PENDENTE", in30Days);
        body.put("caseId", caseId);
        return body;
    }

    @Test
    @DisplayName("a malformed client or case is not found and never reaches the other service")
    void malformedReferences() throws Exception {
        Identity attacker = Identity.create();
        when(clientService.clientExists(eq("a/b"), anyString())).thenThrow(answer(404));
        when(caseService.caseExists(eq("a/b"), anyString())).thenThrow(answer(404));

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(attacker, "/api/financeiro", invoice("a/b", null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("Cliente não encontrado"));
            postAs(attacker, "/api/financeiro", invoice(newId(), "a/b"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("Processo não encontrado"));
        }

        verify(clientService, never()).clientExists(eq("a/b"), anyString());
        verify(caseService, never()).caseExists(eq("a/b"), anyString());
        postAs(Identity.create(), "/api/financeiro", invoice(newId(), newId())).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("a malformed reference is not a successful call, so it cannot close a breaker that is testing recovery")
    void malformedReferencesDoNotCloseTheBreaker() throws Exception {
        breakers.circuitBreaker("cliente-service").transitionToOpenState();
        breakers.circuitBreaker("cliente-service").transitionToHalfOpenState();
        breakers.circuitBreaker("processo-service").transitionToOpenState();
        breakers.circuitBreaker("processo-service").transitionToHalfOpenState();

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/financeiro", invoice("a/b", null)).andExpect(status().isNotFound());
        }
        assertThat(breakers.circuitBreaker("cliente-service").getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/financeiro", invoice(newId(), "a/b")).andExpect(status().isNotFound());
        }
        assertThat(breakers.circuitBreaker("processo-service").getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);
    }

    @Test
    @DisplayName("a refused call does not count as an outage; a failing service does")
    void onlyOutagesOpen() throws Exception {
        when(clientService.clientExists(anyString(), anyString())).thenThrow(answer(404));
        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/financeiro", invoice(newId(), null))
                    .andExpect(status().isServiceUnavailable());
        }
        assertThat(breakers.circuitBreaker("cliente-service").getState()).isEqualTo(CircuitBreaker.State.CLOSED);

        when(caseService.caseExists(anyString(), anyString())).thenThrow(answer(500));
        doReturn(new ExistsResponse(true))
                .when(clientService).clientExists(anyString(), anyString());
        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/financeiro", invoice(newId(), newId()))
                    .andExpect(status().isServiceUnavailable());
        }
        assertThat(breakers.circuitBreaker("processo-service").getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }
}
