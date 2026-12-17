package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.DevBatchReviewService.*;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DevBatchReviewServiceTest {
 final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
 final Authentication actor=mock(Authentication.class);
 final ExerciseMetadataService catalog=mock(ExerciseMetadataService.class);
 final ExerciseVideoReviewService videos=mock(ExerciseVideoReviewService.class);
 final ExerciseRepository exercises=mock(ExerciseRepository.class);
 final ExerciseClassificationProposalRepository proposals=mock(ExerciseClassificationProposalRepository.class);
 final ExerciseClassificationBudgetRepository budget=mock(ExerciseClassificationBudgetRepository.class);
 final DevBatchReviewService service=new DevBatchReviewService(auth,catalog,videos,exercises,proposals,budget,
         Validation.buildDefaultValidatorFactory().getValidator());
 final Item one=new Item(37L,3L,5L,67L,true);
 final Item two=new Item(48L,4L,6L,69L,true);
 final Decision decision=new Decision(true,"Ensaio sintético",List.of(one,two));
 void setup(){
    when(auth.requireIdentity(actor)).thenReturn("synthetic-specialist");
    when(budget.lockPilot()).thenReturn(Optional.of(new ExerciseClassificationBudget()));
    when(catalog.list(null,null,false)).thenReturn(decision.items().stream().map(i->new Summary(i.id(),"test","a","b",State.PROPOSED,List.of())).toList());
    for(var i:decision.items()){
        var rule=DevBatchReviewService.POLICY.get(i.id());
        var p=mock(ExerciseClassificationProposal.class);
        when(p.getId()).thenReturn(i.proposalId());
        when(p.getBaseline()).thenReturn(new ObjectMapper().createObjectNode().put("name","test"));
        when(proposals.findFirstByExerciseIdOrderByIdDesc(i.id())).thenReturn(Optional.of(p));
        when(proposals.lockById(i.proposalId())).thenReturn(Optional.of(p));
        when(exercises.lockForVideoReview(i.id())).thenReturn(Optional.of(new Exercises()));
        var fixture=ExerciseMetadataServiceTest.fixture();
        var json=new ObjectMapper();
        var m=json.convertValue(json.valueToTree(fixture),com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.class);
        m.patterns().clear();m.patterns().add(rule.pattern());
        var entry=new Entry(i.id(),"test","a","b","exercicios/fixture.mp4",State.PROPOSED,i.revision(),m,Set.of());
        when(catalog.detail(i.id())).thenReturn(entry);
        when(catalog.review(eq(i.id()),eq(i.revision()),eq(State.VERIFIED),anyString(),eq("synthetic-specialist"))).thenReturn(entry);
        when(videos.status(i.id())).thenReturn(new ExerciseVideoReviewService.Status(i.id(),"hash",ExerciseVideoReview.State.CONTENT_VERIFIED,i.videoRevision(),false));
    }
 }
 @Test void expandedQueueRequiresCurrentVideoAndSavedRevision(){
    setup();
    long id=401L;
    var proposal=mock(ExerciseClassificationProposal.class);
    when(proposal.getId()).thenReturn(999L);
    when(proposal.getBaseline()).thenReturn(new ObjectMapper().createObjectNode().put("name","test")
        .put("id",id).put("revision",0).put("category","PEITO"));
    when(proposals.findFirstByExerciseIdOrderByIdDesc(id)).thenReturn(Optional.of(proposal));
    when(proposals.lockById(999L)).thenReturn(Optional.of(proposal));
    when(exercises.lockForVideoReview(id)).thenReturn(Optional.of(new Exercises()));
    var meta=catalog.detail(37L).metadata();
    meta.restrictions().clear();
    var entry=new Entry(id,"test","PEITO","b","exercicios/fixture.mp4",State.PROPOSED,1L,meta,Set.of());
    when(catalog.detail(id)).thenReturn(entry);
    when(catalog.list(null,null,false)).thenReturn(List.of(new Summary(id,"test","PEITO","b",State.PROPOSED,List.of())));
    when(videos.status(id)).thenReturn(new ExerciseVideoReviewService.Status(id,"hash",ExerciseVideoReview.State.CONTENT_VERIFIED,7L,false));
    assertEquals(List.of(),service.queue(actor).getFirst().blockers());
    assertThrows(ResponseStatusException.class,()->service.approve(new Decision(true,"test",List.of(new Item(id,1L,6L,999L,true))),actor));
    service.approve(new Decision(true,"test",List.of(new Item(id,1L,7L,999L,true))),actor);
    verify(catalog).review(eq(id),eq(1L),eq(State.VERIFIED),contains("999"),eq("synthetic-specialist"));
 }
 @Test void specialistOnly(){
    doThrow(new AccessDeniedException("denied")).when(auth).requireSpecialist(actor);
    assertThrows(AccessDeniedException.class,()->service.approve(decision,actor));
    verifyNoInteractions(catalog,budget);
 }
 @Test void rejectsMissingConsentDuplicatesClinicalAndUnlisted(){
    for(var d:List.of(new Decision(false,"x",List.of(one)),new Decision(true," ",List.of(one)),
        new Decision(true,"x",List.of(one,one)),new Decision(true,"x",List.of(new Item(37L,3L,5L,67L,false))),
        new Decision(true,"x",List.of(new Item(312L,1L,1L,1L,true))),
        new Decision(true,"x",List.of(new Item(328L,1L,1L,1L,true))))){
        assertThrows(ResponseStatusException.class,()->service.approve(d,actor));
    }
    verifyNoInteractions(catalog,budget);
 }
 @Test void validatesAllBeforeFirstWrite(){
    setup();
    when(videos.status(48)).thenReturn(new ExerciseVideoReviewService.Status(48,"hash",ExerciseVideoReview.State.POTENTIALLY_INCOMPATIBLE,6L,true));
    assertThrows(ResponseStatusException.class,()->service.approve(decision,actor));
    verify(catalog,never()).review(anyLong(),anyLong(),any(),anyString(),anyString());
 }
 @Test void staleMetadataOrVideoOrIncomplete(){
    setup();
    for(var item:List.of(new Item(37L,2L,5L,67L,true),new Item(37L,3L,4L,67L,true),new Item(37L,3L,5L,78L,true)))
        assertThrows(ResponseStatusException.class,()->service.approve(new Decision(true,"x",List.of(item)),actor));
    catalog.detail(37).metadata().functionalCapacity().clear();
    assertThrows(ResponseStatusException.class,()->service.approve(decision,actor));
    verify(catalog,never()).review(anyLong(),anyLong(),any(),anyString(),anyString());
 }
 @Test void explicitDecisionUsesIndividualAudit(){
    setup();assertEquals(2,service.approve(decision,actor).size());
    for(var i:decision.items())verify(catalog).review(eq(i.id()),eq(i.revision()),eq(State.VERIFIED),contains("fonte "+i.proposalId()),eq("synthetic-specialist"));
 }
}
