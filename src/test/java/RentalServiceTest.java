import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import config.ApplicationConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import model.Bicycle;
import model.BicycleStatus;
import model.Customer;
import model.Rental;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import repository.InMemoryRentalRepository;
import repository.RentalRepository;
import service.RentalRejectedException;
import service.RentalService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RentalServiceTest {
    private RentalRepository repository;
    private RentalService service;
    private SimpleMeterRegistry registry;
    private Logger serviceLogger;
    private ListAppender<ILoggingEvent> logEvents;

    @BeforeEach
    void setUp() {
        repository = new InMemoryRentalRepository();
        registry = new SimpleMeterRegistry();
        service = new RentalService(repository, registry, new ApplicationConfig("test", 2, 6));
        serviceLogger = (Logger) LoggerFactory.getLogger(RentalService.class);
        logEvents = new ListAppender<>();
        logEvents.start();
        serviceLogger.addAppender(logEvents);
    }

    @AfterEach
    void detachLogAppender() {
        serviceLogger.detachAppender(logEvents);
        logEvents.stop();
        registry.close();
    }

    @Test
    void enforcesCapacityAndReleasesBikeAfterReturn() {
        service = new RentalService(repository, registry, new ApplicationConfig("dev", 1, 2));
        Customer customer = new Customer(1, "Анна");
        Bicycle first = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);
        Bicycle second = new Bicycle(11, "Горный", BicycleStatus.AVAILABLE);

        assertEquals(2, service.rent(customer, first, 2).getHours());
        assertThrows(RentalRejectedException.class, () -> service.rent(customer, second));
        assertEquals(BicycleStatus.AVAILABLE, second.getStatus());
        assertEquals(1, repository.activeRentalCount());
        service.returnBicycle(first);
        assertTrue(service.rent(customer, second).isActive());
    }

    @Test
    void rejectsInvalidDurationWithoutTakingABicycle() {
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);

        assertThrows(RentalRejectedException.class, () -> service.rent(customer, bicycle, 0));
        assertThrows(RentalRejectedException.class, () -> service.rent(customer, bicycle, -1));
        assertThrows(RentalRejectedException.class, () -> service.rent(customer, bicycle, 7));
        assertEquals(0, repository.activeRentalCount());
        assertEquals(6, service.rent(customer, bicycle, 6).getHours());
    }

    @Test
    void rejectsAnyRentalWhenFleetIsEmpty() {
        service = new RentalService(repository, registry, new ApplicationConfig("test", 0, 6));
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);
        assertThrows(RentalRejectedException.class, () -> service.rent(customer, bicycle));
        assertEquals(0, repository.activeRentalCount());
    }

    @Test
    void earlyReturnRequiresSecretAndDoesNotLogIt() {
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);
        Rental rental = service.rent(new Customer(1, "Анна"), bicycle, 3);
        assertThrows(RentalRejectedException.class, () -> service.finishEarly(bicycle, null));
        assertThrows(RentalRejectedException.class, () -> service.finishEarly(bicycle, "  "));
        assertTrue(rental.isActive());

        String token = UUID.randomUUID().toString();
        service.finishEarly(bicycle, token);
        assertFalse(rental.isActive());
        assertEquals(BicycleStatus.AVAILABLE, bicycle.getStatus());
        assertEquals(0, repository.activeRentalCount());
        assertFalse(logEvents.list.stream().anyMatch(event -> event.getFormattedMessage().contains(token)));
    }

    @Test
    void rentsAvailableBicycle() {
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);

        Rental rental = service.rent(customer, bicycle);

        assertEquals(1, rental.getCustomerId());
        assertEquals(10, rental.getBicycleId());
        assertEquals(BicycleStatus.RENTED, bicycle.getStatus());
        assertTrue(repository.hasActiveRental(10));
        assertTrue(logEvents.list.stream().anyMatch(event -> event.getLevel() == Level.INFO
                && event.getFormattedMessage().contains("Аренда 1 создана")));
        assertMetrics(1, 1, 0, 1, 0);
    }

    @Test
    void doesNotRentAlreadyRentedBicycle() {
        Customer first = new Customer(1, "Анна");
        Customer second = new Customer(2, "Иван");
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);
        service.rent(first, bicycle);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> service.rent(second, bicycle));

        assertTrue(exception.getMessage().contains("уже арендован"));
        assertTrue(logEvents.list.stream().anyMatch(event -> event.getLevel() == Level.WARN
                && event.getFormattedMessage().contains("уже арендован")));
        assertMetrics(2, 1, 1, 1, 1);
    }

    @Test
    void returnsRentedBicycle() {
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);
        service.rent(customer, bicycle);

        service.returnBicycle(bicycle);

        assertEquals(BicycleStatus.AVAILABLE, bicycle.getStatus());
        assertFalse(repository.hasActiveRental(10));
        assertMetrics(2, 2, 0, 1, 0);
    }

    @Test
    void rejectedReturnCountsAsAnErrorWithoutChangingRentalOutcomes() {
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);

        assertThrows(IllegalStateException.class, () -> service.returnBicycle(bicycle));

        assertMetrics(1, 0, 1, 0, 0);
    }

    @Test
    void doesNotRentBicycleUnderMaintenance() {
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(11, "Горный", BicycleStatus.MAINTENANCE);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> service.rent(customer, bicycle));

        assertTrue(exception.getMessage().contains("обслуживании"));
        assertFalse(repository.hasActiveRental(11));
        assertEquals(BicycleStatus.MAINTENANCE, bicycle.getStatus());
        assertMetrics(1, 0, 1, 0, 1);
    }

    @Test
    void doesNotChangeBicycleStatusWhenRentalCannotBeSaved() {
        RentalService failingService = new RentalService(new FailingRentalRepository(), registry,
                new ApplicationConfig("test", 2, 6));
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(12, "Шоссейный", BicycleStatus.AVAILABLE);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> failingService.rent(customer, bicycle));

        assertTrue(exception.getMessage().contains("Хранилище недоступно"));
        assertEquals(BicycleStatus.AVAILABLE, bicycle.getStatus());
        assertTrue(logEvents.list.stream().anyMatch(event -> event.getLevel() == Level.ERROR
                && event.getFormattedMessage().contains("не удалось сохранить аренду")
                && event.getThrowableProxy() != null
                && event.getThrowableProxy().getMessage().equals(exception.getMessage())));
        assertMetrics(1, 0, 1, 0, 0);
    }

    private void assertMetrics(int total, int successes, int errors, int started, int unavailable) {
        assertEquals(total, registry.get("application.operations").counter().count());
        assertEquals(successes, registry.get("application.operations.success").counter().count());
        assertEquals(errors, registry.get("application.operations.error").counter().count());
        assertEquals(started, registry.get("bike.rentals").tag("outcome", "started").counter().count());
        assertEquals(unavailable, registry.get("bike.rentals").tag("outcome", "unavailable").counter().count());
    }

    /** Хранилище, которое имитирует сбой при сохранении аренды. */
    private static final class FailingRentalRepository extends InMemoryRentalRepository {
        @Override
        public void save(Rental rental) {
            throw new IllegalStateException("Хранилище недоступно");
        }
    }
}
