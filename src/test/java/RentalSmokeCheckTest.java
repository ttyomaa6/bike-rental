import config.ApplicationConfig;
import java.nio.file.Path;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class RentalSmokeCheckTest {
    @ParameterizedTest
    @ValueSource(strings = {"dev", "test"})
    void checksExternalProfiles(String profile) {
        Path file = Path.of(System.getProperty("profiles.dir", "config"), profile + ".properties");
        ApplicationConfig config = ApplicationConfig.load(file.toString(), null, profile);
        assertDoesNotThrow(() -> RentalSmokeCheck.run(config));
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "3, 4", "1, 2147483647"})
    void handlesOtherLimits(int capacity, int hours) {
        assertDoesNotThrow(() -> RentalSmokeCheck.run(new ApplicationConfig("dev", capacity, hours)));
    }
}
