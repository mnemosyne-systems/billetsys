/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.init;

import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.Country;
import ai.mnemosyne_systems.model.Entitlement;
import ai.mnemosyne_systems.model.Installation;
import ai.mnemosyne_systems.model.Level;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.Timezone;
import ai.mnemosyne_systems.model.User;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(AppSeederWithoutSampleDataTest.WithoutSampleDataProfile.class)
class AppSeederWithoutSampleDataTest {

    @Inject
    AppSeeder appSeeder;

    @Test
    void seedsReferenceDataOnly() {
        Assertions.assertEquals(0, User.count());
        Assertions.assertEquals(0, Ticket.count());
        Assertions.assertTrue(Country.count() > 0);
        Assertions.assertTrue(Timezone.count() > 0);
        Assertions.assertTrue(Entitlement.count() > 0);
        Assertions.assertTrue(Level.count() > 0);
        Assertions.assertTrue(Category.count() > 0);
        Assertions.assertEquals(1, Installation.count());
    }

    @Test
    void restartChangesNothing() {
        List<Long> before = counts();
        appSeeder.onStart(null);
        Assertions.assertEquals(before, counts());
    }

    private static List<Long> counts() {
        return List.of(User.count(), Company.count(), Ticket.count(), Installation.count(), Country.count(),
                Timezone.count(), Entitlement.count(), Level.count(), Category.count());
    }

    public static class WithoutSampleDataProfile implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("billetsys.seed.sample-data", "false");
        }
    }
}
