package com.moa.domain.user.dto.response;

import com.moa.domain.user.entity.SellerProfile;

public record SellerProfileResponse(String bankName, String accountNumber, String accountHolder) {

    public static SellerProfileResponse from(SellerProfile sellerProfile) {
        return new SellerProfileResponse(sellerProfile.getBankName(), sellerProfile.getAccountNumber(),
                sellerProfile.getAccountHolder());
    }
}
