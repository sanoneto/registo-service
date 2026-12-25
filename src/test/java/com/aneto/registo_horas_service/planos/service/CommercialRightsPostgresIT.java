package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.TrainingRightRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommercialRightsPostgresIT {
    private final UUID client=UUID.randomUUID(), coach=UUID.randomUUID(), id=UUID.randomUUID();
    private final TrainingPlanService generator=mock(TrainingPlanService.class);
    private final TrainingExecutionAuthorization authorization=mock(TrainingExecutionAuthorization.class);
    private final PlanoService plans=mock(PlanoService.class);
    private final Authentication actor=mock(Authentication.class);

    private final ThreadLocal<org.hibernate.Session> currentSession=new ThreadLocal<>();
    private final ThreadLocal<UUID> currentCommand=new ThreadLocal<>();
    private final ObjectMapper mapper=new ObjectMapper().findAndRegisterModules();
    private com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage storage(org.hibernate.Session s){
        return new com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage(
            new JpaRepositoryFactory(s).getRepository(com.aneto.registo_horas_service.planos.repository.PlanoDadosRepository.class),mapper);
    }

    @Test void previousApprovalCannotUnlockNewVersion(){
        var repo=mock(com.aneto.registo_horas_service.planos.repository.PlanoRepository.class);
        var mapper=mock(com.aneto.registo_horas_service.planos.mapper.PlanoMapper.class);
        var svc=new com.aneto.registo_horas_service.planos.service.Impl.PlanoServiceImpl(repo,mapper,null,null);
        var plan=new Plano();
        plan.setId(id);plan.setClienteId(client);plan.setContaAssociada(true);plan.setEspecialista(coach.toString());
        plan.setDataInicio(java.time.LocalDate.now().minusDays(1));plan.setDataFim(java.time.LocalDate.now().plusDays(7));
        plan.setEstadoPlano(com.aneto.registo_horas_service.planos.enums.EstadoPlano.ATIVO);
        plan.setEstadoPedido(com.aneto.registo_horas_service.planos.enums.EstadoPedido.FINALIZADO);
        plan.setAprovadoEm(java.time.Instant.EPOCH);plan.setAprovadoPor(coach);
        when(repo.findForUpdate(id)).thenReturn(Optional.of(plan));
        when(mapper.toResponse(plan)).thenAnswer(c->PlanoResponseDTO.builder().id(id.toString()).contaAssociada(true)
            .especialista(coach.toString()).build());
        assertTrue(svc.lockPlanForUpdate(id).isDisponivel());
        svc.markReviewedRevisionPending(id);
        var pending=svc.lockPlanForUpdate(id);
        assertFalse(pending.isDisponivel());assertNull(plan.getAprovadoEm());assertNull(plan.getAprovadoPor());
        var access=new TrainingExecutionAuthorization(svc,null,null);
        var user=new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(client.toString(),null,
            java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        user.setDetails(new com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername("synthetic"));
        assertEquals(client.toString(),access.requireIdentity(user));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->access.requirePlanAccess(pending,user));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->access.requireExecution(pending,user));
        var expert=new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(coach.toString(),null,
            java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ESPECIALISTA")));
        expert.setDetails(new com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername("reviewer"));
        assertSame(pending,access.requirePlanAccess(pending,expert));
    }

    private void run(SessionFactory sessions,UUID command) {
        sessions.inTransaction(s->{
            var repo=new JpaRepositoryFactory(s).getRepository(TrainingRightRepository.class);
            var service=new TrainingRights(repo,generator,plans,null,authorization,new ObjectMapper());
            currentSession.set(s); currentCommand.set(command);
            try { service.submit(UserProfileRequest.builder().age(36).build(),client,id,command,actor); }
            finally { currentSession.remove();currentCommand.remove(); }
        });
    }

    @Test void cannotDoubleSpendOrChargeAnUnsuccessfulGeneration() throws Exception {
        String url=System.getProperty("rights.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/rights_test"));
        var row=PlanoResponseDTO.builder().id(id.toString()).clienteId(client).contaAssociada(true)
                .especialista(coach.toString()).estadoPedido("PENDENTE").build();
        when(actor.getName()).thenReturn(coach.toString());
        when(authorization.requireIdentity(actor)).thenReturn(coach.toString());
        when(authorization.hasRole(actor,"ESPECIALISTA")).thenReturn(true);
        when(plans.lockPlanForUpdate(id)).thenReturn(row);
        when(plans.getByPlanoById(id)).thenReturn(row);

        when(generator.getOrGeneratePlan(any(),eq(client.toString()),eq(id.toString())))
                .thenThrow(new IllegalStateException("timeout")).thenAnswer(c->new IntelligentPrescriptionTest()
                    .certifiedWeek(client,coach,id,currentCommand.get(),storage(currentSession.get()),mock(TrainingAiQuotaService.class)));
        try(var sessions=new Configuration().addAnnotatedClass(Plano.class).addAnnotatedClass(com.aneto.registo_horas_service.planos.modelos.PlanoDados.class)
                .setProperty("hibernate.connection.url",url)
                .setProperty("hibernate.connection.username","training_test")
                .setProperty("hibernate.connection.password","training_local_test")
                .buildSessionFactory()) {
            String migrations=Files.readString(Path.of("src/main/resources/db/migration/V46__limites_pedidos_treino.sql"))
                +Files.readString(Path.of("src/main/resources/db/migration/V47__direitos_comerciais_treino.sql"))
                +Files.readString(Path.of("src/main/resources/db/migration/V48__associacao_sem_consumo_imediato.sql"));
            sessions.inTransaction(s->s.doWork(db->{
                try(var stmt=db.createStatement()){
                    stmt.execute("""
                        CREATE SCHEMA registos;
                        CREATE SCHEMA billing;
                        CREATE TABLE billing.tb_subscriptions(id bigint,status text,user_public_id uuid, stripe_subscription_id text,
                          current_period_end timestamptz, module_code text,plan_code text);
                        CREATE TABLE billing.tb_payment_history(id bigint,user_public_id uuid,stripe_payment_intent_id text,
                          subscription_id bigint,status text,amount numeric,module_code text,plan_code text);
                        CREATE TABLE billing.training_grant(source text,payment_id bigint,subscription_id bigint,
                          plan_id uuid,expires_at timestamptz,request_id uuid);
                        CREATE TABLE billing.training_refund(payment_intent text,fully_refunded boolean);
                        CREATE TABLE billing.training_access(plan_id uuid,source text,payment text,access_state text,
                          valid_until timestamptz,renew_at timestamptz);
                        CREATE TABLE registos.training_billing_subject(id uuid,public_id uuid);
                        CREATE TABLE registos.planos(id uuid primary key,cliente_id uuid,conta_associada boolean,
                          estado_plano text,estado_pedido text, aprovado_em timestamptz,data_fim date,link text);
                        CREATE TABLE registos.plano_dados(link text primary key,dados jsonb,atualizado_em timestamptz,username text);
                        """);
                    stmt.execute(migrations);
                    var archiveTest=db.setSavepoint();
                    stmt.execute("""
                        DO $$
                        DECLARE c uuid := gen_random_uuid(); p uuid := gen_random_uuid();
                        BEGIN
                          INSERT INTO registos.planos(id,conta_associada,estado_plano,estado_pedido,data_fim,link)
                            VALUES(p,false,'INATIVO','FECHADO',current_date-1,'archive');
                          UPDATE registos.planos SET conta_associada=true WHERE id=p;
                          UPDATE registos.planos SET cliente_id=c WHERE id=p;
                          IF NOT EXISTS (SELECT 1 FROM registos.planos WHERE id=p AND cliente_id=c AND aprovado_em IS NULL
                             AND estado_pedido='FECHADO' AND data_fim=current_date-1 AND associacao_diferida)
                            THEN RAISE EXCEPTION 'archive changed'; END IF;
                          UPDATE registos.planos SET estado_pedido='PENDENTE',data_fim=current_date+7 WHERE id=p;
                          UPDATE registos.planos SET estado_pedido='FINALIZADO',estado_plano='ATIVO' WHERE id=p;
                          BEGIN
                            UPDATE registos.planos SET aprovado_em=now() WHERE id=p;
                            RAISE EXCEPTION 'approval without right';
                          EXCEPTION WHEN check_violation THEN IF SQLERRM <> 'TRAINING_NO_RIGHT' THEN RAISE; END IF; END;
                          INSERT INTO billing.tb_subscriptions VALUES(42,'ACTIVE',c,'renew',now()+interval '1 day','PLANOS_TREINOS',null);
                          UPDATE registos.planos SET cliente_id=c WHERE id=p;
                          IF EXISTS(SELECT FROM registos.training_right WHERE client_id=c) THEN RAISE EXCEPTION 'early debit'; END IF;
                          UPDATE registos.planos SET aprovado_em=now() WHERE id=p;
                          UPDATE registos.planos SET aprovado_em=NULL WHERE id=p;
                          UPDATE registos.planos SET aprovado_em=now() WHERE id=p;
                          IF (SELECT count(*) FROM registos.training_right WHERE client_id=c AND plan_id=p)<>1 THEN RAISE EXCEPTION 'wrong debit'; END IF;
                        END $$;
                        """);
                    db.rollback(archiveTest);
                    stmt.execute("INSERT INTO billing.tb_subscriptions VALUES(1,'ACTIVE','"+client+"','unique',now()+interval '1 day','PLANOS_TREINOS',null)");
                    stmt.execute("INSERT INTO registos.planos VALUES('"+id+"','"+client+"',true,'ATIVO','PENDENTE',null,null,'plan')");
                    stmt.execute("INSERT INTO registos.plano_dados VALUES('plan','{}')");
                }
            }));
            UUID command=UUID.randomUUID();
            assertThrows(IllegalStateException.class,()->run(sessions,command));
            try(var pool=Executors.newFixedThreadPool(2)){
                var start=new CyclicBarrier(2);
                Callable<Boolean> attempt=()->{start.await(5,TimeUnit.SECONDS);run(sessions,command);return true;};
                for(var result:pool.invokeAll(List.of(attempt,attempt))) assertTrue(result.get(10,TimeUnit.SECONDS));
            }
            run(sessions,UUID.randomUUID());
            run(sessions,UUID.randomUUID());
            assertThrows(ResponseStatusException.class,()->run(sessions,UUID.randomUUID()));
            sessions.inTransaction(s->{
                var repo=new JpaRepositoryFactory(s).getRepository(TrainingRightRepository.class);
                assertEquals(0,repo.available(client));
                assertEquals(3,repo.balances(client).getFirst().getUsed());
                assertEquals(0,repo.balances(client).getFirst().getRemaining());
                assertEquals(6L,s.createNativeQuery("select count(*) from registos.training_previous_version",Long.class).getSingleResult());
                var versions=s.createNativeQuery("select cast(content as text) from registos.training_previous_version where plan_record->>'generation_command' is not null",String.class).getResultList();
                assertEquals(3,versions.size());
                var latest=storage(s).load("plan").orElseThrow();
                for(var version:versions){
                    var saved=assertDoesNotThrow(()->mapper.readValue(version,TrainingPlanResponse.class));
                    assertEquals(latest.getDeterministicPrescription(),saved.getDeterministicPrescription());
                    assertEquals(latest.getProgressionSnapshot(),saved.getProgressionSnapshot());
                    assertNull(saved.getClinicalReview());
                    assertEquals(2,saved.getPlan().size());
                }
                assertEquals(1L,s.createNativeQuery("select count(*) from registos.planos",Long.class).getSingleResult());
            });
            verify(generator,times(4)).getOrGeneratePlan(any(),anyString(),anyString());
        }
    }
}
