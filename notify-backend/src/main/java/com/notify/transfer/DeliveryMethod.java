package com.notify.transfer;

import java.util.regex.Pattern;

/** How a transfer package is delivered, and what a valid address looks like for each method. */
public enum DeliveryMethod {
    // A full address: name, @, domain and a top-level domain (policy.admin@sunlife is not enough).
    SECURE_EMAIL("Secure email",
            "^[A-Za-z0-9._%+'-]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*\\.[A-Za-z]{2,}$",
            "Enter a full email address, for example name@sunlife.com."),
    SFTP("Secure file transfer (SFTP)",
            "^sftp://[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?(?::\\d{1,5})?(?:/\\S*)?$",
            "Enter a full SFTP address, for example sftp://files.sunlife.com/transfers.");

    private final String label;
    private final Pattern addressFormat;
    private final String formatMessage;

    DeliveryMethod(String label, String addressFormat, String formatMessage) {
        this.label = label;
        this.addressFormat = Pattern.compile(addressFormat);
        this.formatMessage = formatMessage;
    }

    public String label() {
        return label;
    }

    public boolean accepts(String address) {
        return addressFormat.matcher(address).matches();
    }

    /** Explains the expected address format, shown when an address is refused. */
    public String formatMessage() {
        return formatMessage;
    }
}
