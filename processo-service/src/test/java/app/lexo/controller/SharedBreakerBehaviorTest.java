package app.lexo.controller;

import app.lexo.IntegrationTestBase;
import app.lexo.common.email.EmailTask;
import app.lexo.common.email.RabbitConfig;
import app.lexo.common.user.InternalUser;
import feign.FeignException;
import feign.Request;
import feign.Response;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("One organization cannot open the breaker shared by all (production breaker settings)")
@ExtendWith(OutputCaptureExtension.class)
class SharedBreakerBehaviorTest extends IntegrationTestBase {

    private static final int ENOUGH_TO_OPEN = 6;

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
        breakers.circuitBreaker("auth-service").reset();
    }

    private static FeignException answer(int status) {
        Request request = Request.create(Request.HttpMethod.GET, "/internal", Map.of(), null, null, null);
        return FeignException.errorStatus("call", Response.builder().status(status).request(request).build());
    }

    private Map<String, Object> caseWithResponsible(String responsibleId, String number) {
        Map<String, Object> data = new HashMap<>(caseData(newId(), number));
        data.put("responsavelId", responsibleId);
        return data;
    }

    @Test
    @DisplayName("a malformed client or responsible is not found and never reaches the other service")
    void malformedReferences() throws Exception {
        Identity attacker = Identity.create();
        when(clientService.clientExists(eq("a/b"), anyString())).thenThrow(answer(404));
        when(userService.userExists(eq("a/b"), anyString())).thenThrow(answer(404));

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(attacker, "/api/processos", caseData("a/b", "SB-1" + i))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("Cliente não encontrado"));
            postAs(attacker, "/api/processos", caseWithResponsible("a/b", "SB-2" + i))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("Responsável não encontrado"));
        }

        verify(clientService, never()).clientExists(eq("a/b"), anyString());
        verify(userService, never()).userExists(eq("a/b"), anyString());
        postAs(Identity.create(), "/api/processos", caseWithResponsible(newId(), "SB-3"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("a malformed reference is not a successful call, so it cannot close a breaker that is testing recovery")
    void malformedReferencesDoNotCloseTheBreaker() throws Exception {
        breakers.circuitBreaker("cliente-service").transitionToOpenState();
        breakers.circuitBreaker("cliente-service").transitionToHalfOpenState();
        breakers.circuitBreaker("auth-service").transitionToOpenState();
        breakers.circuitBreaker("auth-service").transitionToHalfOpenState();

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/processos", caseData("a/b", "SB-7" + i)).andExpect(status().isNotFound());
        }
        assertThat(breakers.circuitBreaker("cliente-service").getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/processos", caseWithResponsible("a/b", "SB-8" + i)).andExpect(status().isNotFound());
        }
        assertThat(breakers.circuitBreaker("auth-service").getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);
    }

    @Test
    @DisplayName("removed responsibles do not stop the reminders of the others")
    @SuppressWarnings("unchecked")
    void removedResponsibles(CapturedOutput output) throws Exception {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(userService.findUser(anyString(), anyString())).thenThrow(answer(404));
        Identity id = Identity.create();
        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            deadlineOf(id, newId(), "SB-4" + i);
        }
        Identity other = Identity.create();
        String responsibleId = newId();
        doReturn(new InternalUser(responsibleId, "Ana Lawyer", "ana@firm.com"))
                .when(userService).findUser(eq(responsibleId), anyString());
        deadlineOf(other, responsibleId, "SB-5");

        mvc.perform(post("/internal/cron/notify-deadlines").header("X-Internal-Key", INTERNAL_KEY))
                .andExpect(status().isOk());

        verify(rabbit).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY),
                argThat((Object task) -> task instanceof EmailTask email && "ana@firm.com".equals(email.recipient())));
        assertThat(breakers.circuitBreaker("auth-service").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(output).contains("not found or without e-mail").doesNotContain("auth-service unavailable");
    }

    private void deadlineOf(Identity id, String responsibleId, String number) throws Exception {
        String caseId = idOf(postAs(id, "/api/processos", caseWithResponsible(responsibleId, number))
                .andExpect(status().isCreated()));
        createDeadline(id, caseId, "PRAZO", Duration.ofDays(1));
    }

    @Test
    @DisplayName("a real outage still opens the breaker")
    void outageOpens() throws Exception {
        when(clientService.clientExists(anyString(), anyString())).thenThrow(answer(500));

        for (int i = 0; i < ENOUGH_TO_OPEN; i++) {
            postAs(Identity.create(), "/api/processos", caseData(newId(), "SB-6" + i))
                    .andExpect(status().isServiceUnavailable());
        }

        assertThat(breakers.circuitBreaker("cliente-service").getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }
}
