package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDate;
import java.util.UUID;

@Entity(name = "WorkspaceRecord")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
@Table(schema = "registos", name = "business_entry")
public class BusinessEntry {
    public enum Kind { EXPENSE, EVENT, TEAM, MEMBER }
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "empresa_id") private UUID empresaId;
    @Column(name = "author_id") private UUID authorId;
    @Enumerated(EnumType.STRING) private Kind kind;
    private String title;
    @Column(name = "entry_date") private LocalDate entryDate;
    private int quantity;
    @Column(name = "parent_id") private UUID parentId;
    @Column(name = "member_id") private UUID memberId;

    public BusinessEntry(UUID company, UUID actor, Kind type, String title, LocalDate date,
                         int quantity, UUID parent, UUID member) {
        this.empresaId = company;
        this.authorId = actor;
        this.kind = type;
        this.title = title;
        this.entryDate = date;
        this.quantity = quantity;
        this.parentId = parent;
        this.memberId = member;
    }
}
