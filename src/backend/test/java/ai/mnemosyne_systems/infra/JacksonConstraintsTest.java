/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

@QuarkusTest
class JacksonConstraintsTest {

    private static final int EXPECTED_MAX_STRING_LENGTH = 75 * 1024 * 1024;

    @Inject
    ObjectMapper objectMapper;

    @Test
    void customizerRaisesJsonStringLengthLimit() {
        int maxStringLength = objectMapper.tokenStreamFactory().streamReadConstraints().getMaxStringLength();
        Assertions.assertEquals(EXPECTED_MAX_STRING_LENGTH, maxStringLength);
    }
}
