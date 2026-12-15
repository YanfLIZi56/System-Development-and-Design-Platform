package com.sddp.repository;

import com.sddp.domain.FieldDef;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FieldDefRepository extends JpaRepository<FieldDef, Long> {
    List<FieldDef> findByOwnerTypeAndOwnerIdOrderBySeqAscIdAsc(String ownerType, Long ownerId);
    List<FieldDef> findByOwnerTypeAndOwnerIdIn(String ownerType, List<Long> ownerIds);
    void deleteByOwnerTypeAndOwnerId(String ownerType, Long ownerId);
}
