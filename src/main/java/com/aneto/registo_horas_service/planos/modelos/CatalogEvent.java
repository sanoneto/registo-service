package com.aneto.registo_horas_service.planos.modelos;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Getter @NoArgsConstructor
@Table(schema="registos",name="training_catalog_event")
public class CatalogEvent {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    private Instant happenedAt=Instant.now();
    private String environment,kind,subject,actor;
    @JdbcTypeCode(SqlTypes.JSON) private JsonNode payload;
    public CatalogEvent(String env,String kind,String subject,String actor,JsonNode payload){
        this.environment=env;this.kind=kind;this.subject=subject;this.actor=actor;this.payload=payload;
    }
}
