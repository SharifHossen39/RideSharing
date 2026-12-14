package in.strikes.RideSharing.driver;

import jakarta.persistence.*;

@Entity
@Table(name = "drivers")
public class Driver {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false, length = 254) private String email;
    @Column(nullable = false, length = 30) private String phone;
    @Column(name = "vehicle_description", nullable = false, length = 200) private String vehicleDescription;
    @Column(name = "vehicle_registration_number", nullable = false, length = 50) private String vehicleRegistrationNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private DriverAvailability availability;

    protected Driver() { }

    public Driver(String name, String email, String phone, String vehicleDescription, String vehicleRegistrationNumber) {
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.vehicleDescription = vehicleDescription;
        this.vehicleRegistrationNumber = vehicleRegistrationNumber;
        this.availability = DriverAvailability.AVAILABLE;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getVehicleDescription() { return vehicleDescription; }
    public String getVehicleRegistrationNumber() { return vehicleRegistrationNumber; }
    public DriverAvailability getAvailability() { return availability; }

    public void markBusy() {
        if (availability != DriverAvailability.AVAILABLE) throw new IllegalStateException("Driver is not available");
        availability = DriverAvailability.BUSY;
    }

    public void markAvailable() {
        if (availability != DriverAvailability.BUSY) throw new IllegalStateException("Assigned driver is not busy");
        availability = DriverAvailability.AVAILABLE;
    }
}
