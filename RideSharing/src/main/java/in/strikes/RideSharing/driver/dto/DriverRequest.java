package in.strikes.RideSharing.driver.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record DriverRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 30) String phone,
        @NotBlank @Size(max = 200) String vehicleDescription,
        @NotBlank @Size(max = 50) String vehicleRegistrationNumber) {
    public DriverRequest {
        name = name == null ? null : name.strip();
        email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
        phone = phone == null ? null : phone.strip();
        vehicleDescription = vehicleDescription == null ? null : vehicleDescription.strip();
        vehicleRegistrationNumber = vehicleRegistrationNumber == null ? null : vehicleRegistrationNumber.strip();
    }
}
