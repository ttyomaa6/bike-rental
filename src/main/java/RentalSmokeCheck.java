import config.ApplicationConfig;
import model.Bicycle;
import model.BicycleStatus;
import model.Customer;
import model.Rental;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.InMemoryRentalRepository;
import service.RentalRejectedException;
import service.RentalService;

/** Проверка развернутого приложения на новом хранилище в памяти. */
final class RentalSmokeCheck {
    private static final Logger LOGGER = LoggerFactory.getLogger(RentalSmokeCheck.class);

    private RentalSmokeCheck() {
    }

    static void run(ApplicationConfig config) {
        InMemoryRentalRepository repository = new InMemoryRentalRepository();
        RentalService service = new RentalService(repository, config);
        Customer customer = new Customer(1, "Анна");
        int capacity = config.availableBicycles();
        int limit = config.maxHours();

        if (limit < Integer.MAX_VALUE) {
            expectRejection(service, customer, limit + 1, "Недопустимая продолжительность аренды");
        }
        Bicycle first = new Bicycle(1, "Городской", BicycleStatus.AVAILABLE);
        for (int id = 0; id < capacity; id++) {
            Bicycle bike = id == 0 ? first : new Bicycle(id + 1, "Городской", BicycleStatus.AVAILABLE);
            Rental rental = service.rent(customer, bike, limit);
            if (rental.getHours() != limit || !repository.hasActiveRental(bike.getId())
                    || bike.getStatus() != BicycleStatus.RENTED) {
                throw new IllegalStateException("Аренда на предельный срок не подтверждена");
            }
        }
        // Запрашиваем другой, исправный велосипед, чтобы исключить отказ из-за его статуса.
        expectRejection(service, customer, 1, "Нет доступных велосипедов");
        int active = repository.activeRentalCount();
        if (active != capacity) {
            throw new IllegalStateException("Количество активных аренд не совпадает с размером парка");
        }
        if (active > 0) {
            service.returnBicycle(first);
            if (repository.hasActiveRental(first.getId()) || first.getStatus() != BicycleStatus.AVAILABLE
                    || repository.activeRentalCount() != active - 1) {
                throw new IllegalStateException("Возврат не освободил место в парке");
            }
            service.rent(customer, first, 1);
            if (!repository.hasActiveRental(first.getId()) || repository.activeRentalCount() != active) {
                throw new IllegalStateException("Повторная выдача не подтверждена");
            }
            LOGGER.info("Проверены возврат и повторная выдача велосипеда № 1");
        }
        LOGGER.info("SMOKE OK environment={} active={} maxHours={}", config.environment(), active, limit);
    }

    private static void expectRejection(RentalService service, Customer customer, int hours, String reason) {
        Bicycle spare = new Bicycle(0, "Дорожный", BicycleStatus.AVAILABLE);
        try {
            service.rent(customer, spare, hours);
        } catch (RentalRejectedException exception) {
            if (!reason.equals(exception.getMessage()) || spare.getStatus() != BicycleStatus.AVAILABLE) {
                throw new IllegalStateException("Неверная причина отказа или изменён статус велосипеда", exception);
            }
            LOGGER.info("Подтверждён отказ на {} ч. — {}", hours, reason);
            return;
        }
        throw new IllegalStateException("Ожидался отказ: " + reason);
    }
}
