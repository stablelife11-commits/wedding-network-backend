package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.entity.*;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.exception.TooManyRequestsException;
import com.wedding.weddingnetwork.exception.UnauthorizedException;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.repository.RefreshTokenRepository;
import com.wedding.weddingnetwork.repository.UserAccountRepository;
import com.wedding.weddingnetwork.repository.UserDeviceRepository;
import com.wedding.weddingnetwork.security.AuthenticatedUser;
import com.wedding.weddingnetwork.security.AuthorizationService;
import com.wedding.weddingnetwork.security.JwtService;
import com.wedding.weddingnetwork.service.otp.OtpSender;
import com.wedding.weddingnetwork.service.otp.OtpStore;
import com.wedding.weddingnetwork.util.PhoneNumberUtil;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PersonRepository personRepository;
    private final UserAccountRepository userAccountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserDeviceRepository userDeviceRepository;
    private final LocationService locationService;
    private final PersonAddressService personAddressService;
    private final JwtService jwtService;
    private final OtpStore otpStore;
    private final OtpSender otpSender;
    private final AuthorizationService authorizationService;

    @Value("${app.jwt.refresh-ttl-days:30}")
    private long refreshTtlDays;

    public OtpSendResponse sendOtp(OtpSendRequest request) {
        String phoneE164 = PhoneNumberUtil.normalizeToE164(request.getPhoneNumber());

        if (!otpStore.allowOtpSend(phoneE164)) {
            throw new TooManyRequestsException("Too many OTP requests for this number. Please try again after 15 minutes.");
        }

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        String otpHash = hashOtp(phoneE164, otpCode);
        otpStore.saveOtp(phoneE164, otpHash);
        otpSender.sendOtp(phoneE164, otpCode);

        return OtpSendResponse.builder()
                .message("OTP sent successfully")
                .otpExpiresInSeconds(OtpStore.OTP_TTL_SECONDS)
                .build();
    }

    @Transactional
    public AuthTokenResponse verifyOtp(OtpVerifyRequest request) {
        String phoneE164 = PhoneNumberUtil.normalizeToE164(request.getPhoneNumber());
        String candidateHash = hashOtp(phoneE164, request.getOtp().trim());

        OtpStore.VerifyResult result = otpStore.verifyOtp(phoneE164, candidateHash);
        switch (result) {
            case EXPIRED_OR_NOT_FOUND -> throw new UnauthorizedException("OTP expired or not found. Please request a new OTP.");
            case TOO_MANY_ATTEMPTS -> throw new TooManyRequestsException("Maximum OTP verification attempts exceeded. Please request a new OTP.");
            case INVALID -> throw new UnauthorizedException("Invalid OTP code");
            case VALID -> {
                // Proceed below
            }
        }

        Optional<UserAccount> accountOpt = userAccountRepository.findByPhoneE164(phoneE164);
        if (accountOpt.isPresent()) {
            UserAccount account = accountOpt.get();
            if (!Boolean.TRUE.equals(account.getIsActive())) {
                throw new UnauthorizedException("This account has been deactivated");
            }
            account.setIsVerified(true);
            account.setLastLoginAt(LocalDateTime.now());
            userAccountRepository.save(account);

            Person person = personRepository.findByPersonIdAndDeletedAtIsNull(account.getPersonId())
                    .orElseThrow(() -> new ResourceNotFoundException("Linked person profile not found"));

            return issueSessionTokens(account, person, UUID.randomUUID().toString(), "Login successful");
        }

        String regToken = jwtService.generateRegistrationToken(phoneE164);
        return AuthTokenResponse.builder()
                .registered(false)
                .phoneNumber(phoneE164)
                .registrationToken(regToken)
                .message("OTP verified. Complete profile registration.")
                .build();
    }

    @Transactional
    public AuthTokenResponse register(RegisterProfileRequest request) {
        String phoneE164;
        try {
            phoneE164 = jwtService.parseAndValidateRegistrationPhone(request.getRegistrationToken());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid or expired registration token");
        }

        if (userAccountRepository.existsByPhoneE164(phoneE164)) {
            throw new BadRequestException("Mobile number is already registered");
        }

        LocationRequest nativeLocReq = toLocationRequest(request.getNativeAddress());
        Location nativeLocation = locationService.findOrCreateLocation(nativeLocReq);

        Location currentLocation = nativeLocation;
        if (request.getCurrentAddress() != null) {
            currentLocation = locationService.findOrCreateLocation(toLocationRequest(request.getCurrentAddress()));
        }

        // Reuse unverified genealogy node if a relative pre-registered this phone number without an account
        Person person = personRepository.findByPhoneNumberAndDeletedAtIsNull(phoneE164)
                .orElseGet(Person::new);

        person.setFullName(request.getFullName().trim());
        person.setPhoneNumber(phoneE164);
        person.setGender(request.getGender().toUpperCase().trim());
        person.setBirthYear(request.getBirthYear());
        person.setNativeLocationId(nativeLocation.getLocationId());
        person.setCurrentLocationId(currentLocation.getLocationId());
        person.setWhatsappOptIn(true);
        person.setIsAlive(true);
        Person savedPerson = personRepository.save(person);

        personAddressService.saveInitialAddress(
                savedPerson, "NATIVE", nativeLocation, request.getNativeAddress().getStreetAddress());

        if (request.getCurrentAddress() != null) {
            personAddressService.saveInitialAddress(
                    savedPerson, "CURRENT", currentLocation, request.getCurrentAddress().getStreetAddress());
        } else {
            personAddressService.saveInitialAddress(
                    savedPerson, "CURRENT", nativeLocation, request.getNativeAddress().getStreetAddress());
        }

        UserAccount account = userAccountRepository.save(UserAccount.builder()
                .personId(savedPerson.getPersonId())
                .phoneE164(phoneE164)
                .role("USER")
                .isVerified(true)
                .isActive(true)
                .lastLoginAt(LocalDateTime.now())
                .build());

        log.info("Registered new user accountId={}, personId={}, phone={}",
                account.getAccountId(), savedPerson.getPersonId(), PhoneNumberUtil.maskPhone(phoneE164));

        return issueSessionTokens(account, savedPerson, UUID.randomUUID().toString(), "Profile registered successfully");
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthTokenResponse refresh(RefreshTokenRequest request) {
        String tokenHash = sha256Hex(request.getRefreshToken().trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        LocalDateTime now = LocalDateTime.now();

        if (existing.getRevokedAt() != null) {
            // Reuse of a rotated/revoked token indicates potential theft; revoke entire token family
            refreshTokenRepository.revokeFamily(existing.getFamilyId(), now);
            log.warn("Refresh token reuse detected for accountId={}, familyId={}; revoked family",
                    existing.getAccountId(), existing.getFamilyId());
            throw new UnauthorizedException("Refresh token reuse detected. Please login again.");
        }

        if (existing.getExpiresAt().isBefore(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new UnauthorizedException("Refresh token expired. Please login again.");
        }

        existing.setRevokedAt(now);
        refreshTokenRepository.save(existing);

        UserAccount account = userAccountRepository.findById(existing.getAccountId())
                .orElseThrow(() -> new UnauthorizedException("Account not found"));
        if (!Boolean.TRUE.equals(account.getIsActive())) {
            throw new UnauthorizedException("This account has been deactivated");
        }

        Person person = personRepository.findByPersonIdAndDeletedAtIsNull(account.getPersonId())
                .orElseThrow(() -> new UnauthorizedException("Linked person profile not found"));

        return issueSessionTokens(account, person, existing.getFamilyId(), "Token refreshed");
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        String tokenHash = sha256Hex(request.getRefreshToken().trim());
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            AuthenticatedUser currentUser = authorizationService.getCurrentUserOrNull();
            if (currentUser == null || currentUser.accountId().equals(token.getAccountId())
                    || authorizationService.isSuperAdmin(currentUser)) {
                refreshTokenRepository.revokeFamily(token.getFamilyId(), LocalDateTime.now());
            }
        });
    }

    @Transactional(readOnly = true)
    public CurrentUserResponse getCurrentUser() {
        AuthenticatedUser principal = authorizationService.requireCurrentUser();
        UserAccount account = userAccountRepository.findById(principal.accountId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
        Person person = personRepository.findByPersonIdAndDeletedAtIsNull(account.getPersonId())
                .orElseThrow(() -> new ResourceNotFoundException("Person profile not found"));

        List<PersonAddressResponse> addresses = personAddressService.getAddressesForPerson(person.getPersonId());
        PersonResponse profile = PersonResponse.builder()
                .personId(person.getPersonId())
                .fullName(person.getFullName())
                .gender(person.getGender())
                .phoneNumber(person.getPhoneNumber())
                .whatsappOptIn(person.getWhatsappOptIn())
                .birthYear(person.getBirthYear())
                .isAlive(person.getIsAlive())
                .fatherId(person.getFatherId())
                .motherId(person.getMotherId())
                .hubId(person.getHubId())
                .siblingGroupId(person.getSiblingGroupId())
                .nativeLocationId(person.getNativeLocationId())
                .currentLocationId(person.getCurrentLocationId())
                .addresses(addresses)
                .createdAt(person.getCreatedAt())
                .build();

        return CurrentUserResponse.builder()
                .accountId(account.getAccountId())
                .role(account.getRole())
                .isVerified(account.getIsVerified())
                .profile(profile)
                .build();
    }

    @Transactional
    public void registerFcmToken(FcmTokenRequest request) {
        AuthenticatedUser principal = authorizationService.requireCurrentUser();
        String token = request.getFcmToken().trim();
        String platform = request.getPlatform() != null ? request.getPlatform().toUpperCase().trim() : "ANDROID";

        UserDevice device = userDeviceRepository.findByFcmToken(token)
                .orElseGet(UserDevice::new);
        device.setAccountId(principal.accountId());
        device.setFcmToken(token);
        device.setPlatform(platform);
        userDeviceRepository.save(device);
    }

    private AuthTokenResponse issueSessionTokens(
            UserAccount account, Person person, String familyId, String message) {
        String accessToken = jwtService.generateAccessToken(
                account.getAccountId(),
                person.getPersonId(),
                account.getPhoneE164(),
                account.getRole(),
                person.getHubId()
        );

        String rawRefreshToken = UUID.randomUUID() + "." + UUID.randomUUID();
        RefreshToken refreshEntity = RefreshToken.builder()
                .accountId(account.getAccountId())
                .tokenHash(sha256Hex(rawRefreshToken))
                .familyId(familyId)
                .expiresAt(LocalDateTime.now().plusDays(refreshTtlDays))
                .build();
        refreshTokenRepository.save(refreshEntity);

        return AuthTokenResponse.builder()
                .accessToken(accessToken)
                .refreshToken(rawRefreshToken)
                .expiresInSeconds(jwtService.getAccessTtlSeconds())
                .registered(true)
                .personId(person.getPersonId())
                .fullName(person.getFullName())
                .phoneNumber(person.getPhoneNumber())
                .hubId(person.getHubId())
                .role(account.getRole())
                .message(message)
                .build();
    }

    private LocationRequest toLocationRequest(RegisterProfileRequest.AddressInput addr) {
        return LocationRequest.builder()
                .state(addr.getState())
                .district(addr.getDistrict())
                .villageCity(addr.getVillageCity())
                .placeName(addr.getPlaceName())
                .tehsil(addr.getTehsil())
                .postOffice(addr.getPostOffice())
                .pincode(addr.getPincode())
                .latitude(addr.getLatitude())
                .longitude(addr.getLongitude())
                .googlePlaceId(addr.getGooglePlaceId())
                .build();
    }

    private String hashOtp(String phoneE164, String otpCode) {
        return sha256Hex(phoneE164 + ":" + otpCode);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
