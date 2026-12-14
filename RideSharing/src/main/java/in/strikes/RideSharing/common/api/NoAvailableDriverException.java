package in.strikes.RideSharing.common.api;

public class NoAvailableDriverException extends RuntimeException {
    public NoAvailableDriverException() { super("No driver is currently available"); }
}
