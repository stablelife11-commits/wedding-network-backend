package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.Location;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LocationRepository extends JpaRepository<Location, Long> {

    @Query("""
        SELECT l FROM Location l
        WHERE LOWER(TRIM(l.state)) = LOWER(TRIM(:state))
          AND LOWER(TRIM(l.district)) = LOWER(TRIM(:district))
          AND LOWER(TRIM(l.villageCity)) = LOWER(TRIM(:villageCity))
          AND (
              (:tehsil IS NULL OR TRIM(:tehsil) = '') AND (l.tehsil IS NULL OR TRIM(l.tehsil) = '')
              OR LOWER(TRIM(COALESCE(l.tehsil, ''))) = LOWER(TRIM(COALESCE(:tehsil, '')))
          )
          AND (
              (:pincode IS NULL OR TRIM(:pincode) = '') AND (l.pincode IS NULL OR TRIM(l.pincode) = '')
              OR COALESCE(l.pincode, '') = COALESCE(:pincode, '')
          )
        """)
    Optional<Location> findCanonicalLocation(
            @Param("state") String state,
            @Param("district") String district,
            @Param("tehsil") String tehsil,
            @Param("villageCity") String villageCity,
            @Param("pincode") String pincode
    );

    Optional<Location> findByGooglePlaceId(String googlePlaceId);

    @Query("""
        SELECT l FROM Location l
        WHERE (:state IS NULL OR TRIM(:state) = '' OR l.state = :state)
          AND (:district IS NULL OR TRIM(:district) = '' OR l.district = :district)
          AND (
              :prefix IS NULL OR TRIM(:prefix) = ''
              OR LOWER(l.villageCity) LIKE LOWER(CONCAT(:prefix, '%'))
              OR LOWER(l.placeName) LIKE LOWER(CONCAT(:prefix, '%'))
              OR LOWER(l.district) LIKE LOWER(CONCAT(:prefix, '%'))
              OR l.pincode LIKE CONCAT(:prefix, '%')
          )
        ORDER BY l.villageCity ASC
        """)
    List<Location> suggestLocations(
            @Param("state") String state,
            @Param("district") String district,
            @Param("prefix") String prefix,
            Pageable pageable
    );
}
