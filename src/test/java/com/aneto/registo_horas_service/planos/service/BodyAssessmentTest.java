package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.dto.request.BodyAssessment;
import com.aneto.registo_horas_service.planos.dto.request.BodyAssessment.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BodyAssessmentTest {
    private Reading read(Entry... e) {
        return new Reading(java.time.LocalDate.of(2025,1,1),Method.BIA,List.of(e),Set.of());
    }
    private Entry metric(String key,double n){return new Entry(key,n,Source.DOCUMENT);}
    private BodyAssessment report(Entry... entries){return new BodyAssessment(true,List.of(read(entries)),false);}
    @Test void partial(){report(metric("fatKg",12)).validate();}
    @Test void conflicts(){assertThrows(IllegalArgumentException.class,()->report(metric("weightKg",80),metric("fatKg",40),metric("bodyFat",20)).validate());}
    @Test void unknown(){assertThrows(IllegalArgumentException.class,()->report(metric("raw",2)).validate());}
    @Test void duplicates(){assertThrows(IllegalArgumentException.class,()->report(metric("bmi",22),metric("bmi",23)).validate());}
    @Test void unsigned(){assertThrows(IllegalArgumentException.class,()->new BodyAssessment(false,List.of(read(metric("muscle",30))),false).validate());}
    @Test void chronology(){var row=read(metric("lean",60));assertThrows(IllegalArgumentException.class,()->new BodyAssessment(true,List.of(row,row),false).validate());}
}