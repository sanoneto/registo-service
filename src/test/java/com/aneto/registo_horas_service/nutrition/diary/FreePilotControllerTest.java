package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FreePilotControllerTest {
    @Test void accessAndAdministration() throws Exception {
        UUID admin=UUID.randomUUID(),id=UUID.randomUUID();
        var c=new DiaryController(mock(DiaryService.class),mock(DiaryCatalog.class),admin.toString());
        var pilot=mock(FreePilot.class);
        ReflectionTestUtils.setField(c,"free",pilot);
        c.configurePilot(admin.toString(),false);
        var mvc=MockMvcBuilders.standaloneSetup(c).build();
        var root="/api/v1/training/diary";
        var user=actor(id,"ROLE_USER");
        mvc.perform(get(root+"/access").principal(user)).andExpect(status().isForbidden());
        when(pilot.invited(id)).thenReturn(true);
        mvc.perform(get(root+"/access").principal(user)).andExpect(status().isNoContent());
        mvc.perform(get(root+"/plus").principal(user)).andExpect(status().isForbidden());
        for (String role : List.of("ROLE_ESPECIALISTA","ROLE_PT","ROLE_ADMIN")) {
            var invited=actor(id,role);
            mvc.perform(get(root+"/access").principal(invited)).andExpect(status().isNoContent());
            mvc.perform(get(root+"/plus").principal(invited)).andExpect(status().isForbidden());
        }
        mvc.perform(get(root+"/pilot/quota").principal(actor(admin,"ROLE_ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("manager"));
        mvc.perform(get(root+"/access").principal(actor(UUID.randomUUID(),"ROLE_ESPECIALISTA")))
                .andExpect(status().isForbidden());

        mvc.perform(get(root+"/access").principal(actor(admin,"ROLE_USER"))).andExpect(status().isForbidden());
        mvc.perform(get(root+"/pilot/invitations").principal(actor(admin,"ROLE_ADMIN"))).andExpect(status().isOk());
        verify(pilot).members(admin);
        mvc.perform(put(root+"/pilot/consent").principal(user).contentType("application/json")
                .content("{\"notice\":\"nutrition-v1.1\",\"accepted\":true}")).andExpect(status().isOk());
        verify(pilot).consent(id,"nutrition-v1.1",true);
        when(pilot.invited(id)).thenReturn(false);
        mvc.perform(get(root+"/access").principal(user)).andExpect(status().isForbidden());
    }
    private UsernamePasswordAuthenticationToken actor(UUID id,String role){
        var auth=new UsernamePasswordAuthenticationToken(id.toString(),null,List.of(new SimpleGrantedAuthority(role)));
        auth.setDetails(new VerifiedUsername("synthetic"));
        return auth;
    }
}
