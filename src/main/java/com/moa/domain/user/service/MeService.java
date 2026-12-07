package com.moa.domain.user.service;

import com.moa.domain.user.dto.request.SellerProfileRequest;
import com.moa.domain.user.dto.response.AddressResponse;
import com.moa.domain.user.dto.response.MeResponse;
import com.moa.domain.user.dto.response.SellerProfileResponse;
import com.moa.domain.user.entity.Role;
import com.moa.domain.user.entity.SellerProfile;
import com.moa.domain.user.entity.User;
import com.moa.domain.user.repository.AddressRepository;
import com.moa.domain.user.repository.SellerProfileRepository;
import com.moa.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MeService {

    private final UserRepository userRepository;
    private final AddressRepository addressRepository;
    private final SellerProfileRepository sellerProfileRepository;

    @Transactional(readOnly = true)
    public MeResponse getMe(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("로그인한 회원이 없음: " + userId));
        AddressResponse defaultAddress = addressRepository.findByUserIdAndIsDefaultTrue(userId)
                .map(AddressResponse::from)
                .orElse(null);
        SellerProfileResponse sellerProfile = findSellerProfile(user);
        return new MeResponse(user.getId(), user.getLoginId(), user.getRole(), user.getNickname(),
                user.getRealName(), user.getPhone(), defaultAddress, sellerProfile);
    }

    // 역할 확인은 SecurityConfig(hasRole SELLER)에서 한다. 판매자는 가입 때 계좌가 꼭 생긴다
    @Transactional
    public SellerProfileResponse changeSellerProfile(Long userId, SellerProfileRequest request) {
        SellerProfile sellerProfile = sellerProfileRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("판매자 계좌가 없음: " + userId));
        sellerProfile.changeAccount(request.bankName(), request.accountNumber(), request.accountHolder());
        return SellerProfileResponse.from(sellerProfile);
    }

    // 판매자만 계좌가 있다. 구매자는 null이고 응답에서 빠진다
    private SellerProfileResponse findSellerProfile(User user) {
        if (user.getRole() != Role.SELLER) {
            return null;
        }
        return sellerProfileRepository.findById(user.getId())
                .map(SellerProfileResponse::from)
                .orElse(null);
    }
}
