package app.lexo.controller;

import app.lexo.IntegrationTestBase;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.cloud.openfeign.FeignClientProperties;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Portal while it waits for the other services")
class PortalRemoteCallsBehaviorTest extends IntegrationTestBase {

    @Autowired
    private HikariDataSource pool;

    @Test
    @DisplayName("holds no database connection, so slow services cannot block other organizations")
    void holdsNoConnection() throws Exception {
        Identity id = Identity.create();
        String clientId = bodyOf(postAs(id, "/api/clientes", Map.of("name", "Maria Souza"))
                .andExpect(status().isCreated())).get("id").asText();
        String token = bodyOf(postAs(id, "/api/clientes/" + clientId + "/portal", Map.of())
                .andExpect(status().isOk())).get("token").asText();
        List<Integer> connectionsInUse = new ArrayList<>();
        when(caseClient.casesOfClient(anyString(), anyString())).thenAnswer(call -> {
            connectionsInUse.add(pool.getHikariPoolMXBean().getActiveConnections());
            return List.of();
        });
        when(financeClient.feesOfClient(anyString(), anyString())).thenAnswer(call -> {
            connectionsInUse.add(pool.getHikariPoolMXBean().getActiveConnections());
            return List.of();
        });

        mvc.perform(get("/api/portal/{token}", token)).andExpect(status().isOk());

        assertThat(connectionsInUse).containsExactly(0, 0);
    }

    @Test
    @DisplayName("waits at most two seconds for each service in production")
    void shortTimeouts() throws IOException {
        var production = new MapConfigurationPropertySource(PropertiesLoaderUtils.loadProperties(
                new FileSystemResource("src/main/resources/application.properties")));

        FeignClientProperties.FeignClientConfiguration remote = new Binder(production)
                .bindOrCreate("spring.cloud.openfeign.client", FeignClientProperties.class).getConfig().get("default");

        assertThat(remote).isNotNull();
        assertThat(remote.getConnectTimeout()).isEqualTo(2000);
        assertThat(remote.getReadTimeout()).isEqualTo(2000);
    }
}
