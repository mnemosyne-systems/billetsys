/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import jakarta.ws.rs.WebApplicationException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OranguServiceTest {
    @Test
    void invalidConfigurationDoesNotLeakUserOrGlobalAdmission() {
        OranguService service = new OranguService();
        service.enabled = true;
        service.endpoint = "invalid://endpoint";
        service.mapper = JsonMapper.builder().build();
        service.apiKey = Optional.empty();
        service.model = Optional.empty();
        // Exercise both the same account repeatedly and more accounts than the global cap.
        for (long id = 1; id <= 10; id++) {
            for (long account : new long[] { 1, id }) {
                WebApplicationException failure = Assertions.assertThrows(WebApplicationException.class,
                        () -> service.complete(account, List.of(new OranguService.Turn("user", "Help"))));
                Assertions.assertEquals(503, failure.getResponse().getStatus());
                Assertions.assertEquals("Orangu assistance is unavailable. Please try again later.",
                        failure.getMessage());
            }
        }
    }
}
