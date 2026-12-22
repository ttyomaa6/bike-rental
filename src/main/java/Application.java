import config.ApplicationConfig;
import model.Bicycle;
import model.BicycleStatus;
import model.Customer;
import model.Rental;
import monitoring.MonitoringServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.InMemoryRentalRepository;
import repository.RentalRepository;
import service.RentalRejectedException;
import service.RentalService;

import java.io.IOException;

public class Application {
    private static final Logger LOGGER = LoggerFactory.getLogger(Application.class);

    public static void main(String[] args) throws IOException {
        ApplicationConfig config = ApplicationConfig.load();
        if (args.length > 0 && "--smoke".equals(args[0])) {
            RentalSmokeCheck.run(config);
            return;
        }
        if (args.length > 0 && "--monitoring".equals(args[0])) {
            String host = args.length > 1 ? args[1] : "127.0.0.1";
            MonitoringServer.start(host, config);
            return;
        }

        RentalRepository repository = new InMemoryRentalRepository();
        RentalService service = new RentalService(repository, config);

        Customer anna = new Customer(1, "Анна");
        Customer ivan = new Customer(2, "Иван");
        Bicycle cityBike = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);
        Bicycle mountainBike = new Bicycle(11, "Горный", BicycleStatus.MAINTENANCE);

        if (!tryRent(service, anna, cityBike, 3)) {
            tryRent(service, anna, cityBike, 1);
        }
        tryRent(service, ivan, cityBike, 1);
        tryRent(service, anna, mountainBike, 1);
        tryRent(service, ivan, new Bicycle(12, "Складной", BicycleStatus.AVAILABLE), 1);
        tryRent(service, anna, new Bicycle(13, "Дорожный", BicycleStatus.AVAILABLE), 1);

        if (repository.hasActiveRental(cityBike.getId())) {
            try {
                service.finishEarly(cityBike, System.getenv("RENTAL_ADMIN_TOKEN"));
            } catch (RentalRejectedException exception) {
                LOGGER.info("Досрочное завершение пропущено: {}", exception.getMessage());
            }
        }
    }

    private static boolean tryRent(RentalService service, Customer customer, Bicycle bicycle, int hours) {
        try {
            Rental rental = service.rent(customer, bicycle, hours);
            LOGGER.info("Велосипед {} выдан клиенту {} на {} ч.", rental.getBicycleId(), customer.getName(), hours);
            return true;
        } catch (RentalRejectedException exception) {
            LOGGER.info("Отказ: велосипед {}, срок {} ч. — {}", bicycle.getId(), hours, exception.getMessage());
            return false;
        }
    }
}
