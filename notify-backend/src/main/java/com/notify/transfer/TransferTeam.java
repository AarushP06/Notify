package com.notify.transfer;

/** The Sun Life teams that can receive confirmed-death transfers. */
public enum TransferTeam {
    POLICY_ADMINISTRATION("Policy administration"),
    CLAIMS("Claims");

    private final String label;

    TransferTeam(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
