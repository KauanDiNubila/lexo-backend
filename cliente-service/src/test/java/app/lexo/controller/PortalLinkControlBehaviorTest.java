package app.lexo.controller;

import app.lexo.IntegrationTestBase;
import app.lexo.common.event.DomainEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Who creates portal links, and how they end")
class PortalLinkControlBehaviorTest extends IntegrationTestBase {

    private static final long LIMIT_SECONDS = 20;

    private String client(Identity id, String name) throws Exception {
        return bodyOf(postAs(id, "/api/clientes", Map.of("name", name)).andExpect(status().isCreated()))
                .get("id").asText();
    }

    private String link(Identity id, String clientId) throws Exception {
        return bodyOf(postAs(id, "/api/clientes/" + clientId + "/portal", Map.of()).andExpect(status().isOk()))
                .get("token").asText();
    }

    private Identity colleague(Identity id, String role) {
        return id.colleague(role, "Bruno Colega");
    }

    private static boolean isEvent(DomainEvent event, String type, Identity actor, String clientId) {
        return type.equals(event.type()) && actor.userId().equals(event.userId())
                && actor.orgId().equals(event.organizationId()) && clientId.equals(event.entityId());
    }

    @Test
    @DisplayName("SECRETARIA cannot create a link, which would show the fees, but can end one")
    void secretaryCannotCreate() throws Exception {
        Identity admin = Identity.create();
        Identity secretary = colleague(admin, "SECRETARIA");
        String clientId = client(admin, "Helena Prado");
        when(caseClient.casesOfClient(anyString(), anyString())).thenReturn(List.of());
        when(financeClient.feesOfClient(anyString(), anyString())).thenReturn(List.of());
        String token = link(colleague(admin, "ADVOGADO"), clientId);

        postAs(secretary, "/api/clientes/" + clientId + "/portal", Map.of())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACESSO_NEGADO"));
        mvc.perform(get("/api/portal/{token}", token)).andExpect(status().isOk());

        deleteAs(secretary, "/api/clientes/" + clientId + "/portal").andExpect(status().isNoContent());
        mvc.perform(get("/api/portal/{token}", token)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("creating and ending a link are recorded with their author; ending a missing link is not")
    void linksAreAudited() throws Exception {
        Identity admin = Identity.create();
        Identity lawyer = colleague(admin, "ADVOGADO");
        String clientId = client(admin, "Helena Prado");
        deleteAs(admin, "/api/clientes/" + clientId + "/portal").andExpect(status().isNoContent());
        verify(events, never()).publish(argThat(e -> isEvent(e, "REVOGOU_LINK_PORTAL", admin, clientId)));

        link(lawyer, clientId);
        deleteAs(admin, "/api/clientes/" + clientId + "/portal").andExpect(status().isNoContent());

        verify(events).publish(argThat(e -> isEvent(e, "GEROU_LINK_PORTAL", lawyer, clientId)
                && "Link do portal gerado: Helena Prado".equals(e.description())));
        verify(events).publish(argThat(e -> isEvent(e, "REVOGOU_LINK_PORTAL", admin, clientId)
                && "Link do portal revogado: Helena Prado".equals(e.description())));
    }

    @Test
    @DisplayName("the client shows who created its active link")
    void clientShowsTheAuthor() throws Exception {
        Identity admin = Identity.create();
        String clientId = client(admin, "Helena Prado");
        getAs(admin, "/api/clientes/" + clientId).andExpect(jsonPath("$.portalCriadoPor").value(nullValue()));

        link(colleague(admin, "ADVOGADO"), clientId);

        getAs(admin, "/api/clientes/" + clientId).andExpect(jsonPath("$.portalCriadoPor").value("Bruno Colega"));
        deleteAs(admin, "/api/clientes/" + clientId + "/portal");
        getAs(admin, "/api/clientes/" + clientId).andExpect(jsonPath("$.portalCriadoPor").value(nullValue()));
    }

    @Test
    @DisplayName("ADMIN lists the active links a member created, only in the own organization")
    void linksOfAMember() throws Exception {
        Identity admin = Identity.create();
        Identity lawyer = colleague(admin, "ADVOGADO");
        String active = client(admin, "Beatriz Lima");
        String expired = client(admin, "Carlos Dias");
        String ofAdmin = client(admin, "Diana Reis");
        String revoked = client(admin, "Elisa Melo");
        link(lawyer, active);
        link(lawyer, expired);
        link(lawyer, revoked);
        link(admin, ofAdmin);
        jdbc.update("update clients set portal_token_expires_at = now() - interval '1 day' where id = ?", expired);
        deleteAs(admin, "/api/clientes/" + revoked + "/portal").andExpect(status().isNoContent());
        String url = "/api/clientes/portais?criadoPor=" + lawyer.userId();

        getAs(admin, url).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(active))
                .andExpect(jsonPath("$[0].name").value("Beatriz Lima"));
        getAs(Identity.create(), url).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        getAs(lawyer, url).andExpect(status().isForbidden());
    }

    private boolean hasLink(String clientId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select portal_token_hash is not null from clients where id = ?",
                Boolean.class, clientId));
    }

    @Test
    @DisplayName("ADMIN ends every active link of a member at once, with one record per client")
    void endsTheLinksOfAMember() throws Exception {
        Identity admin = Identity.create();
        Identity lawyer = colleague(admin, "ADVOGADO");
        String first = client(admin, "Beatriz Lima");
        String second = client(admin, "Carlos Dias");
        String ofAdmin = client(admin, "Diana Reis");
        link(lawyer, first);
        link(lawyer, second);
        link(admin, ofAdmin);
        String url = "/api/clientes/portais?criadoPor=" + lawyer.userId();
        deleteAs(lawyer, url).andExpect(status().isForbidden());
        deleteAs(Identity.create(), url).andExpect(status().isNoContent());
        assertThat(hasLink(first)).isTrue();

        deleteAs(admin, url).andExpect(status().isNoContent());

        assertThat(hasLink(first)).isFalse();
        assertThat(hasLink(second)).isFalse();
        assertThat(hasLink(ofAdmin)).isTrue();
        verify(events).publish(argThat(e -> isEvent(e, "REVOGOU_LINK_PORTAL", admin, first)));
        verify(events).publish(argThat(e -> isEvent(e, "REVOGOU_LINK_PORTAL", admin, second)));
        getAs(admin, url).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("when one link cannot be ended, none is")
    void endsAllOrNone() throws Exception {
        Identity admin = Identity.create();
        Identity lawyer = colleague(admin, "ADVOGADO");
        String first = client(admin, "Beatriz Lima");
        String second = client(admin, "Carlos Dias");
        link(lawyer, first);
        link(lawyer, second);
        AtomicInteger revoked = new AtomicInteger();
        doAnswer(call -> {
            if ("REVOGOU_LINK_PORTAL".equals(call.<DomainEvent>getArgument(0).type()) && revoked.incrementAndGet() == 2) {
                throw new IllegalStateException("second link failed");
            }
            return null;
        }).when(events).publish(argThat(e -> true));

        deleteAs(admin, "/api/clientes/portais?criadoPor=" + lawyer.userId())
                .andExpect(status().isInternalServerError());

        assertThat(revoked).hasValue(2);
        assertThat(hasLink(first)).isTrue();
        assertThat(hasLink(second)).isTrue();
    }

    @Test
    @DisplayName("a client edit in progress does not bring back a link that was just ended")
    void editDoesNotRestoreTheLink() throws Exception {
        Identity id = Identity.create();
        String clientId = client(id, "Helena Prado");
        String token = link(id, clientId);
        CountDownLatch editing = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        doAnswer(call -> {
            if ("CLIENTE_ATUALIZADO".equals(call.<DomainEvent>getArgument(0).type())) {
                editing.countDown();
                assertThat(resume.await(LIMIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            }
            return null;
        }).when(events).publish(argThat(e -> true));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> edit = pool.submit(() -> putAs(id, "/api/clientes/" + clientId,
                    Map.of("name", "Helena Prado Lima")).andReturn().getResponse().getStatus());
            assertThat(editing.await(LIMIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            Future<Integer> revocation = pool.submit(() -> deleteAs(id, "/api/clientes/" + clientId + "/portal")
                    .andReturn().getResponse().getStatus());
            try {
                revocation.get(1, TimeUnit.SECONDS);
            } catch (TimeoutException waitingForTheEdit) {
                assertThat(revocation).isNotDone();
            }
            resume.countDown();

            assertThat(edit.get(LIMIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(revocation.get(LIMIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(204);
        } finally {
            resume.countDown();
            pool.shutdownNow();
        }

        mvc.perform(get("/api/portal/{token}", token)).andExpect(status().isNotFound());
        getAs(id, "/api/clientes/" + clientId).andExpect(jsonPath("$.name").value("Helena Prado Lima"));
    }
}
