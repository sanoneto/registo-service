package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DiaryControllerTest {
    private final UUID owner=UUID.randomUUID();
    private final DiaryService service=mock(DiaryService.class);
    private final DiaryController controller=new DiaryController(service,mock(DiaryCatalog.class),owner.toString());
    private static final String PATH="/api/v1/training/diary";

    private UsernamePasswordAuthenticationToken actor(UUID id,String role){
        var auth=new UsernamePasswordAuthenticationToken(id.toString(),null,List.of(new SimpleGrantedAuthority(role)));
        auth.setDetails(new VerifiedUsername("synthetic"));
        return auth;
    }

    @Test void plansArePrivateAndNeverCached() throws Exception {
        var plans=mock(DiaryPlans.class);
        org.springframework.test.util.ReflectionTestUtils.setField(controller,"plans",plans);
        controller.configurePilot(owner.toString(),false);
        var mvc=MockMvcBuilders.standaloneSetup(controller).build();
        var id=UUID.randomUUID();
        mvc.perform(get(PATH+"/plans").principal(actor(UUID.randomUUID(),"ROLE_USER")))
            .andExpect(status().isForbidden());
        verifyNoInteractions(plans);
        var admin=actor(owner,"ROLE_ADMIN");
        when(plans.available(owner,admin,id)).thenReturn(List.of(
            new DiaryPlans.Context(id,DiaryPlans.Goal.STRENGTH,null,null,List.of(DiaryPlans.Slot.TRAINING))));
        mvc.perform(get(PATH+"/plans").param("selected",id.toString()).principal(admin))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$[0].goal").value("STRENGTH"))
            .andExpect(jsonPath("$[0].week[0]").value("TRAINING"));
    }

    @Test void missingPilotAdminDeniesEvenListedUser() throws Exception {
        controller.configurePilot("",false);
        MockMvcBuilders.standaloneSetup(controller).build().perform(get(PATH+"/access")
                .principal(actor(owner,"ROLE_USER"))).andExpect(status().isForbidden());
    }

    @Test void pilotIsPersonalAndClosedUntilExpanded() throws Exception {
        var other=UUID.randomUUID();
        var c=new DiaryController(service,mock(DiaryCatalog.class),owner+","+other);
        c.configurePilot(owner.toString(),false);
        var mvc=MockMvcBuilders.standaloneSetup(c).build();
        mvc.perform(get(PATH+"/access").principal(actor(owner,"ROLE_ADMIN"))).andExpect(status().isNoContent());
        mvc.perform(get(PATH+"/export").param("owner",other.toString()).principal(actor(owner,"ROLE_ADMIN"))).andExpect(status().isOk());
        verify(service).export(owner);
        for(var denied:List.of(actor(other,"ROLE_ADMIN"),actor(other,"ROLE_USER"),actor(owner,"ROLE_USER")))
            mvc.perform(get(PATH+"/access").principal(denied)).andExpect(status().isForbidden());
        c.configurePilot(owner.toString(),true);
        mvc.perform(get(PATH+"/access").principal(actor(other,"ROLE_USER"))).andExpect(status().isNoContent());
        mvc.perform(get(PATH+"/access").principal(actor(other,"ROLE_ADMIN"))).andExpect(status().isForbidden());
    }

    @Test void pilotRejectsUnknownAdminAndOverflow() {
        var ids=java.util.stream.IntStream.range(0,19).mapToObj(i->UUID.randomUUID().toString())
                .collect(java.util.stream.Collectors.joining(","));
        var c=new DiaryController(service,mock(DiaryCatalog.class),owner+","+ids);
        c.configurePilot(owner.toString(),true);
        var tooMany=new DiaryController(service,mock(DiaryCatalog.class),owner+","+ids+","+UUID.randomUUID());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,()->tooMany.configurePilot(owner.toString(),true));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,()->c.configurePilot(UUID.randomUUID().toString(),false));
    }

    @Test void noDelegatedOrUnverifiedAccess() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(controller).build();
        var unverified=actor(owner,"ROLE_USER");
        unverified.setDetails(null);
        for(var user:List.of(unverified,actor(owner,"ROLE_ADMIN"),actor(owner,"ROLE_ESPECIALISTA"),
                actor(owner,"ROLE_EMPRESA"),actor(UUID.randomUUID(),"ROLE_USER"))){
            mvc.perform(get(PATH+"/export").principal(user)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test void ownerComesFromSessionAndEraseRequiresConfirmation() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(controller).build();
        var user=actor(owner,"ROLE_USER");
        mvc.perform(get(PATH+"/export").principal(user).param("owner",UUID.randomUUID().toString()))
                .andExpect(status().isOk());
        verify(service).export(owner);
        mvc.perform(delete(PATH).principal(user).header("X-Confirm-Erase","no")).andExpect(status().isBadRequest());
        verify(service,never()).erase(owner);
        mvc.perform(delete(PATH).principal(user).header("X-Confirm-Erase","APAGAR")).andExpect(status().isOk());
        verify(service).erase(owner);
    }

    @Test void mockRejectsUserContent() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(post(PATH+"/analyses").principal(actor(owner,"ROLE_USER"))
                .header("Idempotency-Key",UUID.randomUUID()).content("texto"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
