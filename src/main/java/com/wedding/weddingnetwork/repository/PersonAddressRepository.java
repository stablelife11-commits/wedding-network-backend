package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.PersonAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PersonAddressRepository extends JpaRepository<PersonAddress, Long> {

    List<PersonAddress> findByPersonIdOrderByIsPrimaryDescAddressIdAsc(Long personId);

    List<PersonAddress> findByPersonIdIn(Collection<Long> personIds);

    Optional<PersonAddress> findByAddressIdAndPersonId(Long addressId, Long personId);

    @Modifying
    @Query("UPDATE PersonAddress pa SET pa.isPrimary = false WHERE pa.personId = :personId AND pa.addressType = :addressType AND pa.isPrimary = true")
    void clearPrimaryForType(@Param("personId") Long personId, @Param("addressType") String addressType);
}

