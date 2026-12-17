package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.JointReviewService.*;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService.Entry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State.*;

class JointReviewServiceTest {
    @TempDir Path path;
    final Authentication actor=mock(Authentication.class);
    final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    final ExerciseMetadataService catalog=mock(ExerciseMetadataService.class);
    final ExerciseVideoReviewService videos=mock(ExerciseVideoReviewService.class);
    final ExerciseRepository exercises=mock(ExerciseRepository.class);
    final ExerciseClassificationProposalRepository proposals=mock(ExerciseClassificationProposalRepository.class);
    final ExerciseClassificationBudgetRepository budget=mock(ExerciseClassificationBudgetRepository.class);
    final ObjectMapper json=new ObjectMapper();
    JointReviewService service;
    @BeforeEach void setup() throws Exception {
        service=new JointReviewService(auth,catalog,videos,exercises,proposals,budget,
                jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator(),json);
    }
    @Test void noImpersonation(){
        doThrow(new org.springframework.security.access.AccessDeniedException("denied")).when(auth).requireSpecialist(actor);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->service.queue(actor));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->service.approve(new Decision(true,List.of()),actor));
        verifyNoInteractions(catalog,videos);
    }
    @Test void refuseUnconfirmedStaleOrOutOfScope(){
        for(var d:List.of(new Decision(false,List.of(new Selection(58,"x",null))),new Decision(true,List.of(new Selection(61,"x",null))),new Decision(true,List.of(new Selection(58,"old",null))))) {
            assertThrows(ResponseStatusException.class,()->service.approve(d,actor));
        }
        verifyNoInteractions(videos,catalog);
    }
    @Test void sevenRulesAndCloudflareReference() throws Exception {
        var specs=json.readValue(getClass().getResourceAsStream("/dev-review-seven.json"),Spec[].class);
        assertEquals(7,specs.length);
        var inventory=new ArrayList<ExerciseMetadataService.Summary>();
        when(catalog.list(null,null,false)).thenReturn(inventory);
        for(var s:specs){
            assertTrue(JointReviewService.compatible(s));
            inventory.add(new ExerciseMetadataService.Summary(s.id(),s.name(),s.category(),null,PENDING_REVIEW,List.of("INCOMPLETE_METADATA")));
            when(catalog.detail(s.id())).thenReturn(new Entry(s.id(),s.name(),s.category(),null,"https://cdn.liveproact.com/exercicios/test.mp4",PENDING_REVIEW,0,null,Set.of()));
            when(videos.status(s.id())).thenReturn(new ExerciseVideoReviewService.Status(s.id(),"hash",ExerciseVideoReview.State.PENDING,null,false));
            var p=mock(ExerciseClassificationProposal.class);
            when(p.getId()).thenReturn(s.proposalId());
            when(p.getBaseline()).thenReturn(json.createObjectNode().put("id",s.id()).put("revision",0).put("name",s.name()).put("category",s.category()));
            when(proposals.findFirstByExerciseIdOrderByIdDesc(s.id())).thenReturn(Optional.of(p));
        }
        var rows=service.queue(actor);
        assertTrue(rows.stream().allMatch(c->c.blocker()==null));
        var item=new Selection(58,rows.get(0).version(),null);
        assertThrows(ResponseStatusException.class,()->service.approve(new Decision(true,List.of(item,item)),actor));
        verifyNoInteractions(budget);
        var simulated=spy(service);
        doReturn(true).when(simulated).matches(any());
        when(auth.requireIdentity(actor)).thenReturn("professional-test");
        when(budget.lockPilot()).thenReturn(Optional.of(mock(ExerciseClassificationBudget.class)));
        for(var s:specs){
            when(exercises.lockForVideoReview(s.id())).thenReturn(Optional.of(mock(Exercises.class)));
            doReturn(proposals.findFirstByExerciseIdOrderByIdDesc(s.id())).when(proposals).lockById(s.proposalId());
            when(videos.record(eq(s.id()),anyString(),isNull(),eq(ExerciseVideoReview.State.CONTENT_VERIFIED),contains("https://cdn.liveproact.com/exercicios/test.mp4"),eq("professional-test")))
                .thenReturn(new ExerciseVideoReviewService.Status(s.id(),"hash",ExerciseVideoReview.State.CONTENT_VERIFIED,1L,false));
            when(catalog.propose(eq(s.id()),eq(0L),eq(s.metadata()),eq(Set.of()),any(),anyString(),eq("professional-test")))
                .thenReturn(new Entry(s.id(),s.name(),s.category(),null,"https://cdn.liveproact.com/exercicios/test.mp4",PROPOSED,1,s.metadata(),Set.of()));
        }
        var decision=new Decision(true,rows.stream().map(c->new Selection(c.spec().id(),c.version(),null)).toList());
        assertEquals(7,simulated.approve(decision,actor).size());
        for(var s:specs)verify(catalog).review(eq(s.id()),eq(1L),eq(VERIFIED),contains("https://cdn.liveproact.com/exercicios/test.mp4"),eq("professional-test"));
    }
}