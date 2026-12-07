package com.smartbuy.dto.request;

import com.smartbuy.entity.Shipment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class ShipmentStatusUpdateRequest {

    @NotNull(message = "Shipment status is required")
    private Shipment.ShipmentStatus status;

    @NotBlank(message = "Current location is required")
    private String location;

    private String description;

    public Shipment.ShipmentStatus getStatus() {
        return status;
    }

    public void setStatus(Shipment.ShipmentStatus status) {
        this.status = status;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
