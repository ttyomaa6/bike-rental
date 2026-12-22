import config.ApplicationConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationConfigTest {
    @TempDir
    Path directory;

    @Test
    void readsBothProfilesAndPrefersJvmProperty() throws IOException {
        String dev = writeConfig("dev", "1", "2");
        String test = writeConfig("test", "0", "6");
        assertEquals(new ApplicationConfig("dev", 1, 2), ApplicationConfig.load(dev, test, "dev"));
        assertEquals(new ApplicationConfig("test", 0, 6), ApplicationConfig.load(null, test, "test"));
    }

    @Test
    void reloadsChangedFile() throws IOException {
        String path = writeConfig("dev", "1", "2");
        assertEquals(2, ApplicationConfig.load(path, null, null).maxHours());
        writeConfig("dev", "1", "4");
        assertEquals(4, ApplicationConfig.load(path, null, null).maxHours());
    }

    @Test
    void rejectsMissingPathOrFile() {
        assertInvalid(null, "app.config");
        assertInvalid("  ", "app.config");
        assertInvalid(directory.resolve("missing.properties").toString(), "missing.properties");
    }

    @Test
    void rejectsMissingRequiredProperty() throws IOException {
        Path file = Files.writeString(directory.resolve("missing-key.properties"),
                "app.environment=dev\nrental.availableBicycles=1\n");
        assertInvalid(file.toString(), "rental.maxHours");
    }

    @Test
    void rejectsUnexpectedProfile() throws IOException {
        String path = writeConfig("test", "2", "6");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ApplicationConfig.load(path, null, "dev"));
        assertTrue(error.getMessage().contains("app.environment"));
    }

    @ParameterizedTest
    @CsvSource({
        "prod, 1, 2, app.environment",
        "'', 1, 2, app.environment",
        "dev, '', 2, rental.availableBicycles",
        "dev, -1, 2, rental.availableBicycles",
        "dev, abc, 2, rental.availableBicycles",
        "test, 2, '', rental.maxHours",
        "test, 2, abc, rental.maxHours",
        "test, 2, 0, rental.maxHours",
        "test, 2, -1, rental.maxHours"
    })
    void rejectsInvalidValues(String environment, String bicycles, String hours, String key) throws IOException {
        assertInvalid(writeConfig(environment, bicycles, hours), key);
    }

    private String writeConfig(String environment, String bicycles, String hours) throws IOException {
        Path path = directory.resolve(environment + ".properties");
        return Files.writeString(path, "app.environment=" + environment + "\nrental.availableBicycles="
                + bicycles + "\nrental.maxHours=" + hours + "\n").toString();
    }

    private void assertInvalid(String path, String key) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ApplicationConfig.load(path, null, null));
        assertTrue(error.getMessage().contains(key));
    }
}
