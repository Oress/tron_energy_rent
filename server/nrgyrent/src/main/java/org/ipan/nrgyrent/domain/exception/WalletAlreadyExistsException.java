package org.ipan.nrgyrent.domain.exception;

public class WalletAlreadyExistsException extends EnergyRentException {
    private final String existingLabel;

    public WalletAlreadyExistsException(String message) {
        this(message, null, null);
    }

    public WalletAlreadyExistsException(String message, Throwable cause) {
        this(message, null, cause);
    }

    private WalletAlreadyExistsException(String message, String existingLabel, Throwable cause) {
        super(message, cause);
        this.existingLabel = existingLabel;
    }

    public static WalletAlreadyExistsException withExistingLabel(String message, String existingLabel) {
        return new WalletAlreadyExistsException(message, existingLabel, null);
    }

    public String getExistingLabel() {
        return existingLabel;
    }
}
