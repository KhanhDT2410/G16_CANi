package com.cani.repository;

import com.cani.entity.WorkerGroup;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkerGroupRepository extends JpaRepository<WorkerGroup, UUID> {

    List<WorkerGroup> findAllByIsActiveTrue();

    @Query("SELECT wg FROM WorkerGroup wg WHERE wg.isActive = true " +
           "AND COALESCE(wg.minSize, 2) <= :maxPackSize " +
           "AND COALESCE(wg.memberCount, 0) >= COALESCE(wg.minSize, 2) " +
           "AND (wg.lastNoShowAt IS NULL OR wg.lastNoShowAt <= :noShowCutoff)")
    List<WorkerGroup> findEligibleCandidateGroups(
            @Param("maxPackSize") int maxPackSize,
            @Param("noShowCutoff") Instant noShowCutoff
    );

    @Query("SELECT wg FROM WorkerGroup wg WHERE wg.isActive = true " +
           "AND COALESCE(wg.minSize, 2) <= :maxPackSize " +
           "AND COALESCE(wg.memberCount, 0) >= COALESCE(wg.minSize, 2) " +
           "AND (wg.lastNoShowAt IS NULL OR wg.lastNoShowAt <= :noShowCutoff) " +
           "AND (wg.centroidLat IS NULL OR wg.centroidLng IS NULL OR " +
           "    (wg.centroidLat BETWEEN :minLat AND :maxLat AND wg.centroidLng BETWEEN :minLng AND :maxLng))")
    List<WorkerGroup> findEligibleCandidateGroupsInBoundingBox(
            @Param("maxPackSize") int maxPackSize,
            @Param("noShowCutoff") Instant noShowCutoff,
            @Param("minLat") double minLat,
            @Param("maxLat") double maxLat,
            @Param("minLng") double minLng,
            @Param("maxLng") double maxLng
    );

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIsActiveTrue(String name);

    Optional<WorkerGroup> findByInviteCodeIgnoreCase(String inviteCode);

    boolean existsByInviteCode(String inviteCode);

    @Query("SELECT wg FROM WorkerGroup wg WHERE " +
           "(:search IS NULL OR LOWER(wg.name) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           " LOWER(wg.skillFocus) LIKE LOWER(CONCAT('%', :search, '%'))) AND " +
           "(:isActive IS NULL OR wg.isActive = :isActive)")
    Page<WorkerGroup> searchWorkerGroups(
            @Param("search") String search,
            @Param("isActive") Boolean isActive,
            Pageable pageable
    );
}
