package com.aneto.registo_horas_service.planos.controller;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.fasterxml.jackson.databind.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController @RequestMapping("/api/admin/exercises")
@PreAuthorize("hasRole('ADMIN')") @RequiredArgsConstructor
public class ExerciseAdminController {
    private final ExerciseRepository repository;
    private final ExerciseVideoService videoService;
    private final ExerciseCatalogMetadataRepository metadata;
    private final ExerciseCatalogChangeRepository changes;
    private final CatalogInsights insights;
    private final TrainingExecutionAuthorization authorization;
    private final ObjectMapper json;

    @GetMapping public List<Exercises> getAll(){return repository.findAll();}
    @GetMapping("/insights") public JsonNode report(@RequestParam(defaultValue="0") int page){
        return insights.report(Math.clamp(page,0,100000));
    }
    public record Decision(String state,String name){}
    @PostMapping("/insights/{key}") public void decide(@PathVariable String key,@RequestBody Decision body,Authentication actor){
        insights.decide(key,body.state(),body.name(),authorization.requireIdentity(actor));
    }
    private Exercises lock(long id){
        return repository.lockForVideoReview(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    private void audit(Exercises e,Authentication actor,String action,JsonNode before){
        var snapshot=json.createObjectNode();
        snapshot.set("before",before);snapshot.set("after",json.valueToTree(e));
        changes.save(new ExerciseCatalogChange(e.getId(),authorization.requireIdentity(actor),action,action,snapshot));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){videoService.evictCache(e.getName());}
        });
    }
    @Transactional @PostMapping public Exercises create(@RequestBody Exercises e,Authentication actor){
        if(e.getId()!=null||e.getName()==null||e.getName().isBlank()||e.getCategory()==null||e.getCategory().isBlank()
            ||e.getVideoUrl()==null||(!e.getVideoUrl().isBlank()&&ExerciseVideoMapper.key(e.getVideoUrl()).isEmpty()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        e.setName(e.getName().strip());e.setArchived(false);
        if(!repository.findByNormalizedName(e.getName()).isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT);
        var saved=repository.saveAndFlush(e);
        metadata.save(new ExerciseCatalogMetadata(saved.getId()));
        audit(saved,actor,"CREATE",null);
        return saved;
    }
    @PostMapping("/bulk") @Transactional public List<Exercises> bulk(@RequestBody List<Exercises> items,Authentication actor){
        return items.stream().map(e->create(e,actor)).toList();
    }
    @PutMapping("/{id}") @Transactional public Exercises update(@PathVariable long id,@RequestBody Exercises input,Authentication actor){
        var e=lock(id);
        if(!Objects.equals(input.getName(),e.getName())||!Objects.equals(input.getVideoUrl(),e.getVideoUrl()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Preserve a identidade e utilize a revisão de vídeo.");
        if(input.getCategory()==null||input.getCategory().isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        JsonNode before=json.valueToTree(e);
        e.setCategory(input.getCategory());e.setSubcategory(input.getSubcategory());e.setClinicalIndications(input.getClinicalIndications());
        audit(e,actor,"EDIT",before);return e;
    }
    @DeleteMapping("/{id}") @Transactional public ResponseEntity<Void> archive(@PathVariable long id,Authentication actor){
        change(id,true,actor);return ResponseEntity.noContent().build();
    }
    @PostMapping("/{id}/restore") @Transactional public void restore(@PathVariable long id,Authentication actor){change(id,false,actor);}
    private void change(long id,boolean archive,Authentication actor){
        var e=lock(id);if(e.isArchived()==archive)return;
        JsonNode before=json.valueToTree(e);e.setArchived(archive);
        audit(e,actor,archive?"ARCHIVE":"RESTORE",before);
    }
}
