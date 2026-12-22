package config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record ApplicationConfig(String environment, int availableBicycles, int maxHours) {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApplicationConfig.class);

    public ApplicationConfig {
        if (!"dev".equals(environment) && !"test".equals(environment)) {
            throw new IllegalArgumentException("app.environment: допускаются только dev и test");
        }
        if (availableBicycles < 0) {
            throw new IllegalArgumentException("rental.availableBicycles: количество не может быть отрицательным");
        }
        if (maxHours <= 0) {
            throw new IllegalArgumentException("rental.maxHours: срок должен быть больше нуля");
        }
    }

    public static ApplicationConfig load() {
        return load(System.getProperty("app.config"), System.getenv("APP_CONFIG"),
                System.getProperty("app.expectedEnvironment"));
    }

    public static ApplicationConfig load(String property, String variable, String expectedEnvironment) {
        String location = property != null ? property : variable;
        try {
            if (location == null || location.isBlank()) {
                throw new IllegalArgumentException("Укажите файл через -Dapp.config или APP_CONFIG");
            }
            ApplicationConfig config = read(Path.of(location));
            if (expectedEnvironment != null && !expectedEnvironment.equals(config.environment())) {
                throw new IllegalArgumentException("app.environment не совпадает с выбранным окружением");
            }
            LOGGER.info("Конфигурация загружена: файл={}, окружение={}, велосипедов={}, максимум часов={}",
                    location, config.environment(), config.availableBicycles(), config.maxHours());
            return config;
        } catch (IllegalArgumentException exception) {
            LOGGER.error("Ошибка конфигурации: {}", exception.getMessage());
            throw exception;
        }
    }

    private static ApplicationConfig read(Path path) {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path)) {
            properties.load(reader);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Не удалось прочитать файл конфигурации: " + path, exception);
        }
        return new ApplicationConfig(required(properties, "app.environment"),
                number(properties, "rental.availableBicycles"), number(properties, "rental.maxHours"));
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Не задан обязательный параметр " + key);
        }
        return value.strip();
    }

    private static int number(Properties properties, String key) {
        String value = required(properties, key);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(key + ": ожидается целое число");
        }
    }
}
