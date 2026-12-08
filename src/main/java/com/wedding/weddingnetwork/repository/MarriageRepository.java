package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.Marriage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface MarriageRepository extends JpaRepository<Marriage, Long> {

    List<Marriage> findByHusbandIdOrWifeId(Long husbandId, Long wifeId);

    @Query("""
        SELECT m.husbandId AS husbandId, m.wifeId AS wifeId, m.status AS status
        FROM Marriage m
        WHERE m.husbandId IN :personIds OR m.wifeId IN :personIds
        """)
    List<MarriageEdgeProjection> findEdgesForPersons(@Param("personIds") Collection<Long> personIds);

    @Query("SELECT COUNT(m) > 0 FROM Marriage m WHERE m.status = 'ACTIVE' " +
           "AND ((m.husbandId = :p1 AND m.wifeId = :p2) OR (m.husbandId = :p2 AND m.wifeId = :p1)) " +
           "AND (:excludeId IS NULL OR m.marriageId <> :excludeId)")
    boolean existsActiveMarriage(
            @Param("p1") Long p1,
            @Param("p2") Long p2,
            @Param("excludeId") Long excludeId
    );

    @Query(value = """
        SELECT
            m.marriage_id AS marriageId,
            h.full_name AS husbandName,
            w.full_name AS wifeName,
            m.wedding_year AS weddingYear,
            l.place_name AS placeName,
            l.district AS district,
            l.state AS state,
            l.latitude AS latitude,
            l.longitude AS longitude
        FROM marriages m
        JOIN persons h ON m.husband_id = h.person_id
        JOIN persons w ON m.wife_id = w.person_id
        JOIN locations l ON m.wedding_location_id = l.location_id
        WHERE h.deleted_at IS NULL
          AND w.deleted_at IS NULL
          AND l.latitude BETWEEN :minLat AND :maxLat
          AND l.longitude BETWEEN :minLng AND :maxLng
        ORDER BY m.marriage_id ASC
        LIMIT 500
        """, nativeQuery = true)
    List<MarriageMapPin> findMarriagesInBounds(
            @Param("minLat") BigDecimal minLat,
            @Param("maxLat") BigDecimal maxLat,
            @Param("minLng") BigDecimal minLng,
            @Param("maxLng") BigDecimal maxLng
    );

    interface MarriageMapPin {
        Long getMarriageId();
        String getHusbandName();
        String getWifeName();
        Short getWeddingYear();
        String getPlaceName();
        String getDistrict();
        String getState();
        BigDecimal getLatitude();
        BigDecimal getLongitude();
    }

    interface MarriageEdgeProjection {
        Long getHusbandId();
        Long getWifeId();
        String getStatus();
    }
}
