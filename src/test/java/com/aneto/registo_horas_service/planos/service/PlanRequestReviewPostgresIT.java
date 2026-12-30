package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.request.WeeklyPreferences;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.modelos.LegacyPlanRead;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.repository.PlanoDadosRepository;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.repository.TrainingRightRepository;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoServiceImpl;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanRequestReviewPostgresIT {
    private static Authentication actor(UUID id, String role) {
        var token = new UsernamePasswordAuthenticationToken(id.toString(),null,AuthorityUtils.createAuthorityList("ROLE_"+role));
        token.setDetails(new VerifiedUsername("synthetic"));
        return token;
    }

    @Test void ownerOnlyRoundTripKeepsTheSamePendingRequestAndTwoVersions() {
        var url=System.getProperty("review.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/weekly_review_test"));
        try(var sessions=new Configuration().addAnnotatedClass(Plano.class).addAnnotatedClass(PlanoDados.class)
                .addAnnotatedClass(LegacyPlanRead.class)
                .setProperty("hibernate.connection.url",url)
                .setProperty("hibernate.connection.username","training_test")
                .setProperty("hibernate.connection.password","training_local_test")
                .setPhysicalNamingStrategy(new org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy())
                .setProperty("hibernate.hbm2ddl.create_namespaces","true")
                .setProperty("hibernate.hbm2ddl.auto","create")
                .buildSessionFactory(); var em=sessions.openSession()) {
            var tx=em.beginTransaction();
            try {
                em.createNativeMutationQuery("create schema auth").executeUpdate();
                em.createNativeMutationQuery("create table auth.tb_users(public_id uuid, role text, username text, enabled boolean)").executeUpdate();
                em.createNativeMutationQuery("create table registos.personal_access(account_id uuid, plan text)").executeUpdate();
                em.createNativeMutationQuery("create table registos.training_effective_access(plan_id uuid,source text,payment text,access_state text,valid_until timestamptz,renew_at timestamptz)").executeUpdate();
                em.createNativeMutationQuery("create table registos.training_previous_version(client_id uuid,plan_id uuid,command_id uuid,actor uuid,plan_record jsonb,content jsonb,primary key(actor,command_id))").executeUpdate();
                var client=UUID.randomUUID();
                var coach=UUID.randomUUID();
                var other=UUID.randomUUID();
                for(var id:List.of(coach,other)){
                    em.createNativeMutationQuery("insert into auth.tb_users values(:id,'ESPECIALISTA','coach',true)").setParameter("id",id).executeUpdate();
                    em.createNativeMutationQuery("insert into registos.personal_access values(:id,'PLANOS_TREINOS')").setParameter("id",id).executeUpdate();
                }
                var factory=new JpaRepositoryFactory(em);
                var plans=factory.getRepository(PlanoRepository.class);
                var rows=factory.getRepository(PlanoDadosRepository.class);
                var rights=factory.getRepository(TrainingRightRepository.class);
                var auth=new TrainingExecutionAuthorization(null,null,null);
                var json=new ObjectMapper().findAndRegisterModules();
                var review=new PlanRequestReviewService(plans,rows,rights,auth,new ProfileValidationService(),json);
                var profile=UserProfileRequest.builder().studentUsername(client.toString()).age(30).heightCm(170d).weightKg(70d)
                        .objective("Força").exerciseHistory("beginner_0_6m").durationPerSession("45 min").frequencyPerWeek(2)
                        .clinicalScreening(new ClinicalScreening(true,false,false,ClinicalScreening.FunctionalCapacity.INDEPENDENT))
                        .weeklyPreferences(new WeeklyPreferences(List.of(List.of("OMBROS"),List.of("CORE")),"Notas")).build();
                var p=new Plano();
                p.setNomeAluno(client.toString());p.setClienteId(client);p.setContaAssociada(true);
                p.setEspecialista(coach.toString());p.setLink("synthetic/profile.json");
                p.setEstadoPedido(EstadoPedido.PENDENTE);p.setEstadoPlano(EstadoPlano.ATIVO);
                plans.save(p);
                rows.save(new PlanoDados(p.getLink(), json.valueToTree(TrainingPlanResponse.builder()
                        .userProfile(profile).validationStatus("AGUARDA_REVISAO").build()),null,null));
                em.flush();em.clear();
                var id=p.getId();
                var expert=actor(coach,"ESPECIALISTA");var user=actor(client,"USER");
                assertThrows(AccessDeniedException.class,()->review.read(id,user));
                assertThrows(AccessDeniedException.class,()->review.returnForChanges(id,"Nota",actor(other,"ESPECIALISTA")));
                assertEquals(profile.getWeeklyPreferences(),review.read(id,expert).getWeeklyPreferences());
                assertThrows(IllegalArgumentException.class,()->review.returnForChanges(id," ",expert));
                review.returnForChanges(id,"Confirmar disponibilidade",expert);
                em.flush();em.clear();
                assertThrows(AccessDeniedException.class,()->review.read(id,actor(other,"USER")));
                assertThrows(AccessDeniedException.class,()->review.returnForChanges(id,"Nota",expert));
                assertThrows(AccessDeniedException.class,()->new PlanoServiceImpl(plans,null,null,em).lockPlanForUpdate(id));
                var returned=plans.dashboardRows(List.of(id)).getFirst();
                assertTrue(returned.getRequestPending());
                assertEquals("Confirmar disponibilidade",returned.getRequestFeedback());
                var updated=review.read(id,user);
                updated.setFrequencyPerWeek(3);
                assertThrows(IllegalArgumentException.class,()->review.resubmit(id,updated,user));
                updated.setFrequencyPerWeek(2);
                updated.setWeeklyPreferences(new WeeklyPreferences(List.of(List.of("COSTAS"),List.of("CORE")),"Sem impacto"));
                updated.setStudentUsername(other.toString());
                review.resubmit(id,updated,user);
                em.flush();em.clear();
                assertThrows(AccessDeniedException.class,()->review.resubmit(id,updated,user));
                assertNull(plans.dashboardRows(List.of(id)).getFirst().getRequestFeedback());
                var revised=review.read(id,expert);
                assertEquals(client.toString(),revised.getStudentUsername());
                assertEquals(updated.getWeeklyPreferences(),revised.getWeeklyPreferences());
                assertEquals(2L,em.createNativeQuery("select count(*) from registos.training_previous_version",Long.class).getSingleResult());
                assertEquals(1L,plans.count());
                assertNull(plans.findById(id).orElseThrow().getAprovadoEm());
            } finally {tx.rollback();}
        }
    }
}
