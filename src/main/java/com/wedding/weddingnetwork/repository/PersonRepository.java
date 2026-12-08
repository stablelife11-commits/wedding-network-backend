package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.Person;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PersonRepository extends JpaRepository<Person, Long> {

    Optional<Person> findByPersonIdAndDeletedAtIsNull(Long personId);

    Page<Person> findByDeletedAtIsNull(Pageable pageable);

    Optional<Person> findByPhoneNumberAndDeletedAtIsNull(String phoneNumber);

    List<Person> findByHubIdAndDeletedAtIsNull(Long hubId);

    boolean existsByPersonIdAndDeletedAtIsNull(Long personId);

    @Query("SELECT p FROM Person p WHERE p.deletedAt IS NULL AND p.personId IN :ids")
    List<Person> findActiveByIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT p FROM Person p WHERE p.deletedAt IS NULL AND (p.fatherId = :personId OR p.motherId = :personId)")
    List<Person> findActiveChildren(@Param("personId") Long personId);

    @Query("""
        SELECT p FROM Person p
        WHERE p.deletedAt IS NULL
          AND p.personId <> :personId
          AND (
              (:fatherId IS NOT NULL AND p.fatherId = :fatherId)
              OR (:motherId IS NOT NULL AND p.motherId = :motherId)
              OR (:siblingGroupId IS NOT NULL AND p.siblingGroupId = :siblingGroupId)
          )
        """)
    List<Person> findSiblings(
            @Param("fatherId") Long fatherId,
            @Param("motherId") Long motherId,
            @Param("siblingGroupId") Long siblingGroupId,
            @Param("personId") Long personId
    );

    /**
     * Single-query MySQL 8 / H2 RECURSIVE CTE checking whether targetPersonId appears
     * in the ancestors of candidateFatherId or candidateMotherId up to 20 generations.
     */
    @Query(value = """
        WITH RECURSIVE ancestors (person_id, father_id, mother_id, depth) AS (
            SELECT p.person_id, p.father_id, p.mother_id, 1
            FROM persons p
            WHERE p.deleted_at IS NULL
              AND (p.person_id = :fatherId OR p.person_id = :motherId)
            UNION ALL
            SELECT parent.person_id, parent.father_id, parent.mother_id, a.depth + 1
            FROM persons parent
            INNER JOIN ancestors a ON (parent.person_id = a.father_id OR parent.person_id = a.mother_id)
            WHERE parent.deleted_at IS NULL AND a.depth < 20
        )
        SELECT COUNT(*) FROM ancestors WHERE person_id = :targetPersonId
        """, nativeQuery = true)
    long countCircularAncestorMatches(
            @Param("targetPersonId") Long targetPersonId,
            @Param("fatherId") Long fatherId,
            @Param("motherId") Long motherId
    );

    // --- Batch BFS Graph Projections (O(frontier) memory, never loads full table) ---

    @Query("""
        SELECT p.personId AS personId, p.fullName AS fullName,
               p.fatherId AS fatherId, p.motherId AS motherId,
               p.siblingGroupId AS siblingGroupId
        FROM Person p
        WHERE p.deletedAt IS NULL AND p.personId IN :ids
        """)
    List<GraphPersonNode> findGraphNodesByPersonIdIn(@Param("ids") Collection<Long> ids);

    @Query("""
        SELECT p.personId AS personId, p.fullName AS fullName,
               p.fatherId AS fatherId, p.motherId AS motherId,
               p.siblingGroupId AS siblingGroupId
        FROM Person p
        WHERE p.deletedAt IS NULL
          AND (p.fatherId IN :parentIds OR p.motherId IN :parentIds)
        """)
    List<GraphPersonNode> findChildrenGraphNodes(@Param("parentIds") Collection<Long> parentIds);

    @Query("""
        SELECT p.personId AS personId, p.fullName AS fullName,
               p.fatherId AS fatherId, p.motherId AS motherId,
               p.siblingGroupId AS siblingGroupId
        FROM Person p
        WHERE p.deletedAt IS NULL AND p.siblingGroupId IN :groupIds
        """)
    List<GraphPersonNode> findSiblingGroupNodes(@Param("groupIds") Collection<Long> groupIds);

    // --- Search Queries (FULLTEXT for >=3 char MySQL queries; sargable prefix otherwise) ---

    @Query(value = """
            SELECT
                p.person_id AS personId,
                p.full_name AS fullName,
                p.phone_number AS phoneNumber,
                p.birth_year AS birthYear,
                p.gender AS gender,
                COALESCE(l.village_city, '') AS villageCity,
                COALESCE(l.tehsil, '') AS tehsil,
                COALESCE(l.district, '') AS district,
                COALESCE(l.state, '') AS state,
                COALESCE(l.pincode, '') AS pincode,
                COALESCE(l.place_name, '') AS placeName
            FROM persons p
            LEFT JOIN locations l ON l.location_id = CASE
                WHEN :addressScope = 'CURRENT' THEN p.current_location_id
                ELSE p.native_location_id
            END
            WHERE p.deleted_at IS NULL
              AND MATCH(p.full_name) AGAINST(:booleanQuery IN BOOLEAN MODE)
              AND (:district IS NULL OR l.district LIKE CONCAT(:district, '%'))
              AND (:village IS NULL OR l.village_city LIKE CONCAT(:village, '%') OR l.place_name LIKE CONCAT(:village, '%'))
              AND (:pincode IS NULL OR l.pincode = :pincode)
            ORDER BY p.full_name ASC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<PersonSearchResult> searchPersonsFulltext(
            @Param("booleanQuery") String booleanQuery,
            @Param("district") String district,
            @Param("village") String village,
            @Param("pincode") String pincode,
            @Param("addressScope") String addressScope,
            @Param("limit") int limit,
            @Param("offset") int offset
    );

    @Query(value = """
            SELECT COUNT(*)
            FROM persons p
            LEFT JOIN locations l ON l.location_id = CASE
                WHEN :addressScope = 'CURRENT' THEN p.current_location_id
                ELSE p.native_location_id
            END
            WHERE p.deleted_at IS NULL
              AND MATCH(p.full_name) AGAINST(:booleanQuery IN BOOLEAN MODE)
              AND (:district IS NULL OR l.district LIKE CONCAT(:district, '%'))
              AND (:village IS NULL OR l.village_city LIKE CONCAT(:village, '%') OR l.place_name LIKE CONCAT(:village, '%'))
              AND (:pincode IS NULL OR l.pincode = :pincode)
            """, nativeQuery = true)
    long countSearchPersonsFulltext(
            @Param("booleanQuery") String booleanQuery,
            @Param("district") String district,
            @Param("village") String village,
            @Param("pincode") String pincode,
            @Param("addressScope") String addressScope
    );

    @Query(value = """
            SELECT
                p.person_id AS personId,
                p.full_name AS fullName,
                p.phone_number AS phoneNumber,
                p.birth_year AS birthYear,
                p.gender AS gender,
                COALESCE(l.village_city, '') AS villageCity,
                COALESCE(l.tehsil, '') AS tehsil,
                COALESCE(l.district, '') AS district,
                COALESCE(l.state, '') AS state,
                COALESCE(l.pincode, '') AS pincode,
                COALESCE(l.place_name, '') AS placeName
            FROM persons p
            LEFT JOIN locations l ON l.location_id = CASE
                WHEN :addressScope = 'CURRENT' THEN p.current_location_id
                ELSE p.native_location_id
            END
            WHERE p.deleted_at IS NULL
              AND (:namePrefix IS NULL OR p.full_name LIKE CONCAT(:namePrefix, '%'))
              AND (:district IS NULL OR l.district LIKE CONCAT(:district, '%'))
              AND (:village IS NULL OR l.village_city LIKE CONCAT(:village, '%') OR l.place_name LIKE CONCAT(:village, '%'))
              AND (:pincode IS NULL OR l.pincode = :pincode)
            ORDER BY p.full_name ASC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<PersonSearchResult> searchPersonsPrefix(
            @Param("namePrefix") String namePrefix,
            @Param("district") String district,
            @Param("village") String village,
            @Param("pincode") String pincode,
            @Param("addressScope") String addressScope,
            @Param("limit") int limit,
            @Param("offset") int offset
    );

    @Query(value = """
            SELECT COUNT(*)
            FROM persons p
            LEFT JOIN locations l ON l.location_id = CASE
                WHEN :addressScope = 'CURRENT' THEN p.current_location_id
                ELSE p.native_location_id
            END
            WHERE p.deleted_at IS NULL
              AND (:namePrefix IS NULL OR p.full_name LIKE CONCAT(:namePrefix, '%'))
              AND (:district IS NULL OR l.district LIKE CONCAT(:district, '%'))
              AND (:village IS NULL OR l.village_city LIKE CONCAT(:village, '%') OR l.place_name LIKE CONCAT(:village, '%'))
              AND (:pincode IS NULL OR l.pincode = :pincode)
            """, nativeQuery = true)
    long countSearchPersonsPrefix(
            @Param("namePrefix") String namePrefix,
            @Param("district") String district,
            @Param("village") String village,
            @Param("pincode") String pincode,
            @Param("addressScope") String addressScope
    );

    interface PersonSearchResult {
        Long getPersonId();
        String getFullName();
        String getPhoneNumber();
        Short getBirthYear();
        String getGender();
        String getVillageCity();
        String getTehsil();
        String getDistrict();
        String getState();
        String getPincode();
        String getPlaceName();
    }

    interface GraphPersonNode {
        Long getPersonId();
        String getFullName();
        Long getFatherId();
        Long getMotherId();
        Long getSiblingGroupId();
    }
}
