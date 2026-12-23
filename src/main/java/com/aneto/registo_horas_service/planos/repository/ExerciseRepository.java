package com.aneto.registo_horas_service.planos.repository;


import com.aneto.registo_horas_service.planos.modelos.Exercises;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExerciseRepository extends JpaRepository<Exercises, Long> {
    @Query(value="SELECT catalog_equipment FROM registos.exercises WHERE id = :id", nativeQuery=true)
    Optional<String> catalogEquipment(@Param("id") long id);

    interface ProfessionalRow {
        Long getId();
        String getEquipment();
    }

    @Query(value="SELECT id, catalog_equipment AS equipment FROM registos.exercises WHERE catalog_equipment IS NOT NULL",nativeQuery=true)
    java.util.List<ProfessionalRow> professionalRows();

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically=true, flushAutomatically=true)
    @Query("update Exercises e set e.videoUrl=:reference where e.id=:id and (e.videoUrl=:previous or (e.videoUrl is null and :previous is null))")
    int updateVideoReference(@Param("id") long id,@Param("previous") String previous,@Param("reference") String reference);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Exercises e where e.id = :id")
    Optional<Exercises> lockForVideoReview(@Param("id") long id);

    @Query("select e from Exercises e where lower(trim(e.name)) = lower(trim(:name)) order by e.id")
    List<Exercises> findByNormalizedName(@Param("name") String name);
    Optional<Exercises> findByName(String name);

    Optional<Exercises> findByNameIgnoreCase(String name);

    @Query("""
            SELECT e FROM Exercises e
            WHERE LOWER(TRIM(e.category)) = LOWER(TRIM(:category))
              AND LOWER(TRIM(e.subcategory)) = LOWER(TRIM(:subcategory))
              AND (:excludeName IS NULL OR TRIM(:excludeName) = '' OR LOWER(TRIM(e.name)) <> LOWER(TRIM(:excludeName)))
            """)
    List<Exercises> findByCategoryAndSubcategoryExcludingName(
            @Param("category") String category,
            @Param("subcategory") String subcategory,
            @Param("excludeName") String excludeName
    );

    @Query("""
            SELECT e FROM Exercises e
            WHERE LOWER(TRIM(e.category)) = LOWER(TRIM(:category))
              AND (:excludeName IS NULL OR TRIM(:excludeName) = '' OR LOWER(TRIM(e.name)) <> LOWER(TRIM(:excludeName)))
            """)
    List<Exercises> findByCategoryExcludingName(
            @Param("category") String category,
            @Param("excludeName") String excludeName
    );
}
