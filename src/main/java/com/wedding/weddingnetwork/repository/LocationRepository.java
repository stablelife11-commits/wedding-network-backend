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

    @Query("SELECT DISTINCT l.district FROM Location l WHERE l.district IS NOT NULL ORDER BY l.district ASC")
List<String> findDistinctDistricts();

@Query("""
    SELECT DISTINCT l.tehsil FROM Location l
    WHERE l.tehsil IS NOT NULL
      AND (:district IS NULL OR LOWER(l.district) = LOWER(:district))
    ORDER BY l.tehsil ASC
    """)
List<String> findDistinctTehsils(@Param("district") String district);

@Query("""
    SELECT DISTINCT l.postOffice FROM Location l
    WHERE l.postOffice IS NOT NULL
      AND (:district IS NULL OR LOWER(l.district) = LOWER(:district))
      AND (:tehsil IS NULL OR LOWER(l.tehsil) = LOWER(:tehsil))
    ORDER BY l.postOffice ASC
    """)
List<String> findDistinctPostOffices(@Param("district") String district, @Param("tehsil") String tehsil);

@Query("""
    SELECT DISTINCT l.villageCity FROM Location l
    WHERE l.villageCity IS NOT NULL
      AND (:district IS NULL OR LOWER(l.district) = LOWER(:district))
      AND (:tehsil IS NULL OR LOWER(l.tehsil) = LOWER(:tehsil))
      AND (:postOffice IS NULL OR LOWER(l.postOffice) = LOWER(:postOffice))
    ORDER BY l.villageCity ASC
    """)
List<String> findDistinctVillages(
        @Param("district") String district,
        @Param("tehsil") String tehsil,
        @Param("postOffice") String postOffice
);
}
