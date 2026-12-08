package com.training.tracking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Health on a port of its own, open without a token for the container healthcheck, and nothing else
 * of the actuator reachable, as the main application.yml sets it up.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ManagementPortFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @LocalManagementPort
    private int managementPort;

    @Test
    void readinessAndLivenessAnswerWithoutAToken() {
        assertThat(management("/actuator/health/readiness").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(management("/actuator/health/readiness").getBody()).contains("\"UP\"");
        assertThat(management("/actuator/health/liveness").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void noOtherEndpointIsExposed() {
        for (String path : new String[] {"/actuator/env", "/actuator/heapdump", "/actuator/configprops",
                "/actuator/metrics", "/actuator/beans"}) {
            assertThat(management(path).getStatusCode()).as(path).isIn(HttpStatus.NOT_FOUND, HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    void theApiPortServesNoActuator() {
        assertThat(restTemplate.getForEntity("/actuator/health/readiness", String.class).getStatusCode())
                .isNotEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<String> management(String path) {
        return restTemplate.getForEntity("http://localhost:" + managementPort + path, String.class);
    }
}
