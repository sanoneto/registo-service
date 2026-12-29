package com.aneto.registo_horas_service.nutrition.diary;

import org.springframework.data.jpa.repository.*;
import java.util.*;

interface DiaryRequests extends JpaRepository<DiaryRequest,UUID> {
    @Query(value="select id from registos.nutrition_quota_lock where id=1 for update",nativeQuery=true)
    int lockQuota();
    Optional<DiaryRequest> findByOwnerIdAndRequestKey(UUID owner, UUID key);
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<DiaryRequest> findByOwnerIdAndId(UUID owner, UUID id);
    List<DiaryRequest> findByOwnerIdOrderByCreatedAt(UUID owner);
    void deleteByOwnerId(UUID owner);
}
