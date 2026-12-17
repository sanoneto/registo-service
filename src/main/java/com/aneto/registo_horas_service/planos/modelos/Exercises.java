package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Data
@org.hibernate.annotations.DynamicUpdate
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "exercises", schema = "REGISTOS")
public class Exercises {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @com.fasterxml.jackson.annotation.JsonProperty(access=com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    private boolean archived;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(name = "video_url", nullable = false)
    private String videoUrl;

    private String category;

    @Column(name = "subcategory")
    private String subcategory; // pode ser null

    @Column(name = "clinical_indications", length = 500)
    private String clinicalIndications;
}