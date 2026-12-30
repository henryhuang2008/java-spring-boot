package orderintake.exception;

public class ReplayAdmissionClosedException extends RuntimeException {
    public ReplayAdmissionClosedException() {
        super("Replay is paused while admission or database writes are paused");
    }
}
