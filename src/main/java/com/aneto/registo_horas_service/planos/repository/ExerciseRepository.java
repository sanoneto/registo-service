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
