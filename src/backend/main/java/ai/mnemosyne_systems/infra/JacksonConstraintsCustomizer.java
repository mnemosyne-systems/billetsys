/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import io.quarkus.jackson.JsonFactoryBuilderCustomizer;
import jakarta.inject.Singleton;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.json.JsonFactoryBuilder;

@Singleton
public class JacksonConstraintsCustomizer implements JsonFactoryBuilderCustomizer {

    // 50 MiB binary uploads expand to roughly 67 MiB as base64 data URLs.
    private static final int MAX_JSON_STRING_LENGTH = 75 * 1024 * 1024;

    @Override
    public void customize(JsonFactoryBuilder builder) {
        builder.streamReadConstraints(StreamReadConstraints.builder().maxStringLength(MAX_JSON_STRING_LENGTH).build());
    }
}
