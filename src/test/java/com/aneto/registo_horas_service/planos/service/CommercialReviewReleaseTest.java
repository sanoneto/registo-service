package com.aneto.registo_horas_service.planos.service;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.aneto.registo_horas_service.planos.service.CommercialReviewController.*;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class CommercialReviewReleaseTest {
    @Test void scope() {
        var ctx=new ApplicationContextRunner().withUserConfiguration(CommercialCatalogueConfiguration.class)
            .withBean(ExerciseClassificationProposalRepository.class,()->mock(ExerciseClassificationProposalRepository.class))
            .withBean(ExerciseRepository.class,()->mock(ExerciseRepository.class))
            .withBean(jakarta.validation.Validator.class,()->mock(jakarta.validation.Validator.class))
            .withPropertyValues("spring.profiles.active=prod","training.prescription.commercial=true",
                "training.prescription.persistence=true","training.prescription.v1-only=true");
        ctx.run(c->assertTrue(c.getBeansOfType(TechnicalCatalogue.class).isEmpty()));
        ctx.withPropertyValues("training.catalog.dynamic=true").run(c->{
            assertEquals(1,c.getBeansOfType(TechnicalCatalogue.class).size());
            new CommercialPrescriptionConfiguration(c.getEnvironment());
        });
    }
    @Test void inferenceDoesNotApproveOrOverrideRejection() throws Exception {
        var t=new TechnicalCatalogue(mock(ExerciseClassificationProposalRepository.class),mock(ExerciseRepository.class),
            jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator());
        t.loadEvidence();
        var data=new ObjectMapper().readTree(getClass().getResourceAsStream("/catalog-technical-v1.json"));
        int usable=0;
        for(var s:data){
            long id=s.get("id").asLong();
            var e=Exercises.builder().id(id).name(s.get("name").asText()).category(s.get("category").asText())
                .subcategory(s.get("subcategory").asText(null)).clinicalIndications(s.get("tags").asText()).build();
            var row=new ExerciseCatalogMetadata(id);
            var candidate=t.resolve(e,row,null);
            assertEquals(ExerciseCatalogMetadata.State.PENDING_REVIEW,row.getState());
            if(candidate==null)continue;
            usable++;
            assertTrue(TechnicalCatalogue.inferred(candidate.revision()));
            assertNull(t.resolve(e,row,com.fasterxml.jackson.databind.node.NullNode.instance));
            e.setArchived(true);
            assertNull(t.resolve(e,row,null));
            e.setArchived(false);
            e.setName("Outra variante");
            assertNull(t.resolve(e,row,null));
        }
        assertTrue(usable>0);
        System.out.println("Inferred candidates "+usable);
    }
    @Test void review() throws Exception {
        var auth=mock(TrainingExecutionAuthorization.class);
        var catalog=mock(ExerciseMetadataService.class);
        var videos=mock(ExerciseVideoReviewService.class);
        var exercises=mock(ExerciseRepository.class);
        var actor=mock(Authentication.class);
        var mapper=new ObjectMapper();
        var specs=mapper.readValue(getClass().getResourceAsStream("/catalog-evidence-v1.json"),Evidence[].class);
        var validator=jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();
        var api=new CommercialReviewController(auth,catalog,videos,exercises,validator,"https://cdn.liveproact.com",mapper);
        when(auth.requireIdentity(actor)).thenReturn("labpt");
        assertThrows(ResponseStatusException.class,()->api.queue(actor));
        verify(auth).requireSpecialist(actor);
        String user=UUID.randomUUID().toString();
        when(auth.requireIdentity(actor)).thenReturn(user);
        for(var s:specs){
            String url=s.reference().replace("https://cdn.liveproact.com/","");
            when(catalog.detail(s.id())).thenReturn(new ExerciseMetadataService.Entry(s.id(),s.name(),s.category(),s.subcategory(),url,
                    ExerciseCatalogMetadata.State.PENDING_REVIEW,0,null,Set.of()));
            when(exercises.lockForVideoReview(s.id())).thenReturn(Optional.of(new Exercises()));
            when(videos.status(s.id())).thenReturn(new ExerciseVideoReviewService.Status(s.id(),"hash",ExerciseVideoReview.State.PENDING,null,false));
        }
        var cards=api.queue(actor);
        assertEquals(20,cards.size());
        for(var c:cards)assertNull(c.blocker(),c.proposal().id()+" "+c.blocker());
        var items=cards.stream().map(c->new Item(c.proposal().id(),c.proposal().evidence(),null)).toList();
        assertThrows(ResponseStatusException.class,()->api.approve(new Decision(false,items),actor));
        assertThrows(ResponseStatusException.class,()->api.approve(new Decision(true,List.of(items.get(0),items.get(0))),actor));
        assertThrows(ResponseStatusException.class,()->api.approve(new Decision(true,List.of(new Item(79,"stale",null))),actor));
        verify(catalog,never()).confirmEvidence(anyLong(),any(),any(),any());
        when(videos.record(anyLong(),eq("hash"),isNull(),eq(ExerciseVideoReview.State.CONTENT_VERIFIED),anyString(),eq(user)))
            .thenReturn(new ExerciseVideoReviewService.Status(1,"hash",ExerciseVideoReview.State.CONTENT_VERIFIED,1L,false));
        assertEquals(20,api.approve(new Decision(true,items),actor).size());
        verify(catalog,times(20)).confirmEvidence(anyLong(),any(),contains("SHA256"),eq(user));
    }
}

