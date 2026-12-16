package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.NutritionService;
import lombok.RequiredArgsConstructor;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/training/nutrition/{id}")
public class NutritionController {
    private final NutritionService service;
    @GetMapping
    public ResponseEntity<NutritionService.View> view(@PathVariable UUID id,Authentication actor){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.view(id,actor));
    }
    @PostMapping("/proposal")
    public ResponseEntity<?> prepare(@PathVariable UUID id, Authentication actor,
            @RequestBody com.aneto.registo_horas_service.planos.service.NutritionEngine.Input input){
        try{return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.prepare(id,actor,input));}
        catch(org.springframework.web.server.ResponseStatusException e){
            if(e.getStatusCode().value()!=422)throw e;
            return ResponseEntity.unprocessableEntity().body(java.util.Map.of("reason",e.getReason()));
        }
    }
    @PostMapping
    public NutritionService.Revision save(@PathVariable UUID id,Authentication actor,@RequestBody NutritionService.Command command){
        return service.apply(id,actor,command);
    }
}
