package com.aneto.registo_horas_service.registoHoras.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import java.util.Map;

@Order(0)
@RestControllerAdvice(assignableTypes={BusinessHoursController.class, RegistroHorasController.class, CommercialController.class})
public class HoursErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Void> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).build();
    }
    @ExceptionHandler({DataIntegrityViolationException.class,org.springframework.dao.OptimisticLockingFailureException.class})
    ResponseEntity<Map<String,String>> conflict() {
        return ResponseEntity.status(409).body(Map.of("message","Conflito de dados. Atualize antes de repetir."));
    }
}
