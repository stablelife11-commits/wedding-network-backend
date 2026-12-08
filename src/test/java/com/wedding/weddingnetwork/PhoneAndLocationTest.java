package com.wedding.weddingnetwork;

import com.wedding.weddingnetwork.dto.LocationRequest;
import com.wedding.weddingnetwork.dto.PincodeLookupResponse;
import com.wedding.weddingnetwork.entity.IndiaPincodeMaster;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.repository.IndiaPincodeMasterRepository;
import com.wedding.weddingnetwork.service.LocationService;
import com.wedding.weddingnetwork.util.PhoneNumberUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class PhoneAndLocationTest {

    @Autowired
    private LocationService locationService;

    @Autowired
    private IndiaPincodeMasterRepository pincodeMasterRepository;

    @BeforeEach
    void seedPincodes() {
        if (pincodeMasterRepository.findByPincodeOrderByPostOfficeAsc("230204").isEmpty()) {
            pincodeMasterRepository.save(IndiaPincodeMaster.builder()
                    .pincode("230204")
                    .postOffice("Kunda S.O")
                    .tehsil("Kunda")
                    .district("Pratapgarh")
                    .state("Uttar Pradesh")
                    .latitude(new BigDecimal("25.72190000"))
                    .longitude(new BigDecimal("81.51500000"))
                    .build());
        }
    }

    @Test
    void phoneNumberNormalizationAndMasking() {
        assertEquals("+919876543210", PhoneNumberUtil.normalizeToE164("9876543210"));
        assertEquals("+919876543210", PhoneNumberUtil.normalizeToE164("09876543210"));
        assertEquals("+919876543210", PhoneNumberUtil.normalizeToE164("919876543210"));
        assertEquals("+919876543210", PhoneNumberUtil.normalizeToE164("+91 98765-43210"));
        assertEquals("+91******3210", PhoneNumberUtil.maskPhone("+919876543210"));

        assertThrows(BadRequestException.class, () -> PhoneNumberUtil.normalizeToE164("12345"));
        assertThrows(BadRequestException.class, () -> PhoneNumberUtil.normalizeToE164(""));
    }

    @Test
    void locationCanonicalDeduplicationAndPincodeLookup() {
        LocationRequest first = LocationRequest.builder()
                .state("Uttar Pradesh")
                .district("Pratapgarh")
                .tehsil("Kunda")
                .villageCity("Manikpur")
                .pincode("230204")
                .build();

        LocationRequest duplicateWithDifferentCase = LocationRequest.builder()
                .state("  uttar pradesh ")
                .district("pratapgarh")
                .tehsil("KUNDA")
                .villageCity("manikpur ")
                .pincode("230204")
                .build();

        Location loc1 = locationService.findOrCreateLocation(first);
        Location loc2 = locationService.findOrCreateLocation(duplicateWithDifferentCase);

        assertNotNull(loc1.getLocationId());
        assertEquals(loc1.getLocationId(), loc2.getLocationId());

        PincodeLookupResponse lookup = locationService.lookupByPincode("230204");
        assertEquals("Uttar Pradesh", lookup.getState());
        assertEquals("Pratapgarh", lookup.getDistrict());
        assertEquals("Kunda", lookup.getTehsil());
        assertTrue(lookup.getPostOffices().contains("Kunda S.O"));
    }
}

