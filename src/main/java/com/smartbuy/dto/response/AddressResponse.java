package com.smartbuy.dto.response;

import com.smartbuy.entity.Address;

import java.time.LocalDateTime;

public record AddressResponse(
        Long id,
        String recipientName,
        String phoneNumber,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String postalCode,
        String country,
        String addressType,
        boolean isDefault,
        LocalDateTime createdAt
) {
    public static AddressResponse fromEntity(Address address) {
        return new AddressResponse(
                address.getId(),
                address.getRecipientName(),
                address.getPhoneNumber(),
                address.getAddressLine1(),
                address.getAddressLine2(),
                address.getCity(),
                address.getState(),
                address.getPostalCode(),
                address.getCountry(),
                address.getAddressType(),
                address.isDefault(),
                address.getCreatedAt()
        );
    }
}
