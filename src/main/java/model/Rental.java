package model;

public class Rental {
    private final int id;
    private final int customerId;
    private final int bicycleId;
    private final int hours;
    private boolean active = true;

    public Rental(int id, int customerId, int bicycleId, int hours) {
        this.id = id;
        this.customerId = customerId;
        this.bicycleId = bicycleId;
        this.hours = hours;
    }

    public int getHours() {
        return hours;
    }

    public int getId() {
        return id;
    }

    public int getCustomerId() {
        return customerId;
    }

    public int getBicycleId() {
        return bicycleId;
    }

    public boolean isActive() {
        return active;
    }

    public void close() {
        active = false;
    }
}
