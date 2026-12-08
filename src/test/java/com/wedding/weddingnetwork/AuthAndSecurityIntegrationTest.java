package com.wedding.weddingnetwork;

import com.wedding.weddingnetwork.dto.AuthTokenResponse;
import com.wedding.weddingnetwork.dto.OtpSendRequest;
import com.wedding.weddingnetwork.dto.OtpVerifyRequest;
import com.wedding.weddingnetwork.dto.RefreshTokenRequest;
import com.wedding.weddingnetwork.dto.RegisterProfileRequest;
import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.repository.EventRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.service.otp.OtpSender;
import com.wedding.weddingnetwork.service.otp.OtpStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoSpyBean
    private OtpSender otpSender;

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private OtpStore otpStore;

    private AuthTokenResponse onboardUser(String rawPhone, String fullName, String gender) throws Exception {
        String normalized = "+91" + rawPhone;
        mockMvc.perform(post("/api/auth/otp/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OtpSendRequest(rawPhone))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otpExpiresInSeconds").value(300));

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(otpSender, atLeastOnce()).sendOtp(eq(normalized), otpCaptor.capture());
        String otp = otpCaptor.getValue();

        MvcResult verifyResult = mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OtpVerifyRequest(rawPhone, otp))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registered").value(false))
                .andReturn();

        AuthTokenResponse verifyResp = objectMapper.readValue(
                verifyResult.getResponse().getContentAsString(), AuthTokenResponse.class);
        assertNotNull(verifyResp.getRegistrationToken());

        RegisterProfileRequest registerReq = RegisterProfileRequest.builder()
                .registrationToken(verifyResp.getRegistrationToken())
                .fullName(fullName)
                .gender(gender)
                .birthYear((short) 1995)
                .nativeAddress(RegisterProfileRequest.AddressInput.builder()
                        .state("Uttar Pradesh")
                        .district("Varanasi")
                        .tehsil("Pindra")
                        .villageCity("Shivpur")
                        .pincode("221001")
                        .streetAddress("Ward 4")
                        .build())
                .build();

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registered").value(true))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();

        return objectMapper.readValue(regResult.getResponse().getContentAsString(), AuthTokenResponse.class);
    }

    @Test
    void fullOtpJwtRotationReuseTheftDetectionAndIdorProtection() throws Exception {
        // 1. Unauthenticated access to protected route -> 401
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // 2. Register User A & User B via OTP flow
        AuthTokenResponse userA = onboardUser("9811111111", "Aarav Sharma", "MALE");
        AuthTokenResponse userB = onboardUser("9822222222", "Vikram Singh", "MALE");

        // 3. Authenticated /me returns profile + role
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + userA.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.fullName").value("Aarav Sharma"))
                .andExpect(jsonPath("$.profile.phoneNumber").value("+919811111111"))
                .andExpect(jsonPath("$.role").value("USER"));

        // 4. Refresh token rotation
        MvcResult refreshRes = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(userA.getRefreshToken()))))
                .andExpect(status().isOk())
                .andReturn();
        AuthTokenResponse rotated = objectMapper.readValue(
                refreshRes.getResponse().getContentAsString(), AuthTokenResponse.class);
        assertNotEquals(userA.getRefreshToken(), rotated.getRefreshToken());

        // 5. Reusing already-rotated refresh token triggers theft detection -> 401 AND revokes family
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(userA.getRefreshToken()))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(rotated.getRefreshToken()))))
                .andExpect(status().isUnauthorized());

        // 6. IDOR Protection: User B cannot edit User A's person profile -> 403
        mockMvc.perform(put("/api/network/person/" + userA.getPersonId())
                        .header("Authorization", "Bearer " + userB.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Hacked Name\",\"gender\":\"MALE\"}"))
                .andExpect(status().isForbidden());

        // 7. IDOR Protection: User B cannot enqueue invitations for User A's event -> 403
        Event eventA = eventRepository.save(Event.builder()
                .eventTitle("Aarav Wedding")
                .eventDate(LocalDateTime.now().plusDays(30))
                .hostPersonId(userA.getPersonId())
                .build());

        mockMvc.perform(post("/api/invitations/enqueue/" + eventA.getEventId())
                        .header("Authorization", "Bearer " + userB.getAccessToken()))
                .andExpect(status().isForbidden());

        // 8. GlobalExceptionHandler: 405 Method Not Allowed & 400 Validation Error & 409 Conflict sanitized
        mockMvc.perform(delete("/api/auth/me")
                        .header("Authorization", "Bearer " + userB.getAccessToken()))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(post("/api/network/person")
                        .header("Authorization", "Bearer " + userB.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.fullName").exists());

        // Duplicate person phone triggers sanitized 400/409 without SQL details
        Person existing = personRepository.findById(userA.getPersonId()).orElseThrow();
        assertNotNull(existing);
        mockMvc.perform(post("/api/network/person")
                        .header("Authorization", "Bearer " + userB.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Duplicate\",\"gender\":\"MALE\",\"phoneNumber\":\"9811111111\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", not(containsString("SQL"))));

        // 9. Search endpoint returns PageResponse with masked phone for other user
        mockMvc.perform(get("/api/network/persons/search")
                        .header("Authorization", "Bearer " + userB.getAccessToken())
                        .param("name", "Aarav")
                        .param("district", "Varanasi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].fullName").value("Aarav Sharma"))
                .andExpect(jsonPath("$.content[0].phoneNumber").value("+91******1111"));

        // 10. OTP rate limiting: max 3 sends per 15 min per phone, max 5 failed verify attempts
        String ratePhone = "9844444444";
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/otp/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new OtpSendRequest(ratePhone))))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/auth/otp/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OtpSendRequest(ratePhone))))
                .andExpect(status().isTooManyRequests());

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/auth/otp/verify")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new OtpVerifyRequest(ratePhone, "000000"))))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OtpVerifyRequest(ratePhone, "000000"))))
                .andExpect(status().isTooManyRequests());
    }
}

