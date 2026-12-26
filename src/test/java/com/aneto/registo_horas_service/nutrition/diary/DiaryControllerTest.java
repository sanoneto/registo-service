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
