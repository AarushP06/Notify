package com.notify.transfer;

import java.time.Instant;

public record TransferDestinationResponse(
        TransferTeam team, String teamLabel,
        DeliveryMethod method, String methodLabel,
        String address, String savedBy, Instant savedAt) {

    static TransferDestinationResponse from(TransferDestination destination) {
        return new TransferDestinationResponse(
                destination.getTeam(), destination.getTeam().label(),
                destination.getMethod(), destination.getMethod().label(),
                destination.getAddress(), destination.getSavedBy(), destination.getSavedAt());
    }
}
