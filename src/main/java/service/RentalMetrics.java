package service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.function.Supplier;

final class RentalMetrics {
    private final Counter operations;
    private final Counter successes;
    private final Counter errors;
    private final Counter startedRentals;
    private final Counter unavailableBicycles;

    RentalMetrics(MeterRegistry registry) {
        operations = Counter.builder("application.operations")
                .description("Rental and return requests")
                .register(registry);
        successes = Counter.builder("application.operations.success")
                .description("Successful rentals and returns")
                .register(registry);
        errors = Counter.builder("application.operations.error")
                .description("Rejected or failed rentals and returns")
                .register(registry);
        startedRentals = rentalCounter(registry, "started");
        unavailableBicycles = rentalCounter(registry, "unavailable");
    }

    <T> T recordOperation(Supplier<T> operation) {
        operations.increment();
        try {
            T result = operation.get();
            successes.increment();
            return result;
        } catch (RuntimeException exception) {
            errors.increment();
            throw exception;
        }
    }

    void recordOperation(Runnable operation) {
        recordOperation(() -> {
            operation.run();
            return null;
        });
    }

    void recordStartedRental() {
        startedRentals.increment();
    }

    void recordUnavailableBicycle() {
        unavailableBicycles.increment();
    }

    private static Counter rentalCounter(MeterRegistry registry, String outcome) {
        return Counter.builder("bike.rentals")
                .description("Bicycle rental requests by availability outcome")
                .tag("outcome", outcome)
                .register(registry);
    }
}
