package com.moa.domain.auth.service;

import com.moa.domain.auth.dto.request.AddressRequest;
import com.moa.domain.auth.dto.request.BuyerSignupRequest;
import com.moa.domain.auth.dto.request.LoginRequest;
import com.moa.domain.auth.dto.request.SellerSignupRequest;
import com.moa.domain.user.entity.Address;
import com.moa.domain.user.entity.Role;
import com.moa.domain.user.entity.SellerProfile;
import com.moa.domain.user.entity.User;
import com.moa.domain.user.repository.AddressRepository;
import com.moa.domain.user.repository.SellerProfileRepository;
import com.moa.domain.user.repository.UserRepository;
import com.moa.global.error.ApiException;
import com.moa.global.error.ErrorCode;
import java.time.LocalDateTime;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final SellerProfileRepository sellerProfileRepository;
    private final AddressRepository addressRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository userRepository, SellerProfileRepository sellerProfileRepository,
            AddressRepository addressRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.sellerProfileRepository = sellerProfileRepository;
        this.addressRepository = addressRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // users와 기본 배송지는 한 트랜잭션. 하나라도 실패하면 둘 다 안 생긴다
    @Transactional
    public User signupBuyer(BuyerSignupRequest request) {
        User user = saveUser(request.loginId(), request.password(), Role.BUYER,
                request.nickname(), request.realName(), request.phone());
        saveDefaultAddress(user, request.address());
        return user;
    }

    @Transactional
    public User signupSeller(SellerSignupRequest request) {
        User user = saveUser(request.loginId(), request.password(), Role.SELLER,
                request.nickname(), request.realName(), request.phone());
        sellerProfileRepository.save(new SellerProfile(user, request.bankName(),
                request.accountNumber(), request.accountHolder()));
        saveDefaultAddress(user, request.address());
        return user;
    }

    // 없는 아이디와 틀린 비밀번호는 같은 응답. 정지 여부는 비밀번호가 맞을 때만 알려준다
    @Transactional(readOnly = true)
    public User authenticate(LoginRequest request) {
        User user = userRepository.findByLoginId(request.loginId())
                .orElseThrow(() -> new ApiException(ErrorCode.LOGIN_FAILED));
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(ErrorCode.LOGIN_FAILED);
        }
        if (user.isSuspended()) {
            throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
        }
        return user;
    }

    private User saveUser(String loginId, String password, Role role, String nickname,
            String realName, String phone) {
        User user = new User(loginId, passwordEncoder.encode(password), role, nickname,
                realName, phone, LocalDateTime.now());
        // 먼저 조회해서 막지 않는다. 조회와 저장 사이에 다른 요청이 끼어들 수 있어서
        // DB 유니크 제약을 최종 방어선으로 두고 그 예외를 409로 바꾼다
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(duplicateErrorCode(e));
        }
    }

    private ErrorCode duplicateErrorCode(DataIntegrityViolationException e) {
        String message = String.valueOf(e.getMostSpecificCause().getMessage());
        if (message.contains(User.UK_NICKNAME)) {
            return ErrorCode.DUPLICATE_NICKNAME;
        }
        if (message.contains(User.UK_LOGIN_ID)) {
            return ErrorCode.DUPLICATE_LOGIN_ID;
        }
        throw e;
    }

    private void saveDefaultAddress(User user, AddressRequest request) {
        addressRepository.save(Address.defaultOf(user, request.recipientName(), request.recipientPhone(),
                request.zipCode(), request.address1(), request.address2(), request.deliveryNote()));
    }
}
