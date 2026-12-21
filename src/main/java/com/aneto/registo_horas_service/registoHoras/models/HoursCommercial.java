package com.aneto.registo_horas_service.registoHoras.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor
@Table(schema = "registos", name = "hours_commercial")
public class HoursCommercial {
    @Id
    @Column(name = "owner_name")
    private String owner;
    @Version
    private Long revision;
    @Column(nullable = false, columnDefinition = "text")
    private String settings;

    public HoursCommercial(String owner, String settings) {
        this.owner = owner;
        this.settings = settings;
    }

    public void update(String settings) {
        this.settings = settings;
    }
}
