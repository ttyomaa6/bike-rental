package monitoring;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import config.ApplicationConfig;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import model.Bicycle;
import model.BicycleStatus;
import model.Customer;
import model.Rental;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.InMemoryRentalRepository;
import service.RentalRejectedException;
import service.RentalService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

public final class MonitoringServer {
    private static final Logger LOGGER = LoggerFactory.getLogger(MonitoringServer.class);
    private static final int PORT = 8081;
    private static final String TEXT = "text/plain; charset=utf-8";
    private static final String PROMETHEUS_TEXT = "text/plain; version=0.0.4; charset=utf-8";

    private MonitoringServer() {
    }

    public static void start(String host, ApplicationConfig config) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(host, PORT), 0);
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        RentalService service = new RentalService(new InMemoryRentalRepository(), registry, config);
        Customer customer = new Customer(1, "Анна");
        Bicycle bicycle = new Bicycle(10, "Городской", BicycleStatus.AVAILABLE);

        route(server, "/metrics", "GET", exchange -> respond(exchange, 200, PROMETHEUS_TEXT, registry.scrape()));
        route(server, "/rent", "POST", exchange -> executeOperation(exchange, () -> {
            Rental rental = service.rent(customer, bicycle);
            return "Аренда %d создана%n".formatted(rental.getId());
        }));
        route(server, "/return", "POST", exchange -> executeOperation(exchange, () -> {
            service.returnBicycle(bicycle);
            return "Велосипед возвращён\n";
        }));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            registry.close();
        }, "monitoring-shutdown"));
        server.start();
        LOGGER.info("Сервер мониторинга запущен на {}:{}", host, PORT);
    }

    private static void route(HttpServer server, String path, String method, HttpHandler handler) {
        server.createContext(path, exchange -> {
            try (exchange) {
                if (!path.equals(exchange.getRequestURI().getPath())) {
                    respond(exchange, 404, TEXT, "Ресурс не найден\n");
                } else if (!method.equals(exchange.getRequestMethod())) {
                    exchange.getResponseHeaders().set("Allow", method);
                    respond(exchange, 405, TEXT, "Метод не поддерживается\n");
                } else {
                    handler.handle(exchange);
                }
            }
        });
    }

    private static void executeOperation(HttpExchange exchange, Supplier<String> operation) throws IOException {
        String message;
        try {
            message = operation.get();
        } catch (RentalRejectedException exception) {
            respond(exchange, 409, TEXT, exception.getMessage() + "\n");
            return;
        } catch (RuntimeException exception) {
            LOGGER.error("Ошибка операции {}", exchange.getRequestURI().getPath(), exception);
            respond(exchange, 500, TEXT, "Ошибка выполнения операции\n");
            return;
        }
        respond(exchange, 200, TEXT, message);
    }

    private static void respond(HttpExchange exchange, int status, String contentType, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }
}
