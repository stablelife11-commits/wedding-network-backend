package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.IndiaPincodeMaster;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IndiaPincodeMasterRepository extends JpaRepository<IndiaPincodeMaster, Long> {
    List<IndiaPincodeMaster> findByPincodeOrderByPostOfficeAsc(String pincode);
}

