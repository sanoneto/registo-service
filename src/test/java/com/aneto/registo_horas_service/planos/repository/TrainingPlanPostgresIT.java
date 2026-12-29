package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.time.Instant;
import com.aneto.registo_horas_service.planos.controller.PlanoController;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoServiceImpl;
import com.aneto.registo_horas_service.planos.service.PlanLifecycleService;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.junit.jupiter.api.Assertions.*;

class TrainingPlanPostgresIT {
    @Test
    void exactOwnershipLookupAndReviewedJsonAreCompatibleWithLegacyStorage() throws Exception {
        String url = System.getProperty("training.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/training_phase_one_test"),
                "Serve um PostgreSQL descartável local com o nome training_phase_one_test.");
        var mapper = new ObjectMapper().findAndRegisterModules();
        String key = "planos/aluno/plan/legacy.json";
        try (var sessions = new Configuration()
                .addAnnotatedClass(Plano.class).addAnnotatedClass(PlanoDados.class)
                .addAnnotatedClass(com.aneto.registo_horas_service.planos.modelos.LegacyPlanRead.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "training_test")
                .setProperty("hibernate.connection.password", "training_local_test")
                .setPhysicalNamingStrategy(new org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy())
                .setProperty("hibernate.hbm2ddl.create_namespaces", "true")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory()) {
            var legacy = mapper.readTree("""
                    {"userProfile":{"studentName":"Aluno"},"summary":"Plano legado","plan":[]}
                    """);
            sessions.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var plans = repositories.getRepository(PlanoRepository.class);
                var contents = repositories.getRepository(PlanoDadosRepository.class);
                var plan = new Plano();
                plan.setNomeAluno("aluno");
                plan.setEstadoPlano(EstadoPlano.ATIVO);
                plan.setEstadoPedido(EstadoPedido.FINALIZADO);
                plan.setLink(key);
                plans.save(plan);
                contents.save(new PlanoDados(key, legacy, null, "Aluno"));
                var privatePlan = new Plano();
                privatePlan.setNomeAluno("owner-id");
                privatePlan.setClienteId(new java.util.UUID(0, 901));
                privatePlan.setContaAssociada(true);
                privatePlan.setEspecialista("reviewer-id");
                privatePlan.setEstadoPlano(EstadoPlano.ATIVO);
                privatePlan.setEstadoPedido(EstadoPedido.PENDENTE);
                privatePlan.setLink("fixture/private");
                plans.save(privatePlan);
                var historical = new Plano();
                historical.setNomeAluno("private client");
                historical.setEspecialista("formerCoach");
                historical.setEstadoPlano(EstadoPlano.INATIVO);
                historical.setEstadoPedido(EstadoPedido.FECHADO);
                historical.setDataFim(java.time.LocalDate.of(2020,1,1));
                historical.setLink("historical/private");
                historical.setContaAssociada(false);
                plans.saveAndFlush(historical);
                var reader = new java.util.UUID(0, 902);
                var page = org.springframework.data.domain.PageRequest.of(0, 1);
                assertEquals(0, plans.findVisiblePlans(false,true,reader.toString(),null,null,page).getTotalElements());
                session.createNativeMutationQuery("""
                     insert into registos.legacy_plan_read(plan_id,reader_id,reader_kind,original_name,original_link)
                     values (:id,:reader,'SPECIALIST','formerCoach','historical/private')
                     """).setParameter("id",historical.getId()).setParameter("reader",reader).executeUpdate();
                assertEquals(1, plans.findVisiblePlans(false,true,reader.toString(),null,EstadoPlano.INATIVO,page).getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false,false,reader.toString(),null,null,page).getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false,true,reader.toString(),"private",null,page).getTotalElements());
                session.createNativeMutationQuery("create schema if not exists auth").executeUpdate();
                session.createNativeMutationQuery("create table auth.tb_users(public_id uuid,enabled boolean,role text)").executeUpdate();
                session.createNativeMutationQuery("create table registos.personal_access(account_id uuid,plan text)").executeUpdate();
                session.createNativeMutationQuery("insert into auth.tb_users values (:reader,true,'ESPECIALISTA')")
                        .setParameter("reader",reader).executeUpdate();
                session.createNativeMutationQuery("insert into registos.personal_access values (:reader,'PLANOS_TREINOS')")
                        .setParameter("reader",reader).executeUpdate();
                var service = new PlanoServiceImpl(plans,org.mapstruct.factory.Mappers.getMapper(com.aneto.registo_horas_service.planos.mapper.PlanoMapper.class),null,session);
                var storage = mock(PlanoDbStorage.class);
                var auth = new TrainingExecutionAuthorization(service,storage,null);
                var actor = new UsernamePasswordAuthenticationToken(reader.toString(),null,
                        AuthorityUtils.createAuthorityList("ROLE_ESPECIALISTA"));
                actor.setDetails(new VerifiedUsername("formerCoach"));
                var mvc = MockMvcBuilders.standaloneSetup(new PlanoController(new PlanLifecycleService(auth,plans),
                        service,null,auth)).build();
                try {
                    mvc.perform(get("/api/v1/planos?page=0&size=100").principal(actor))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                            .andExpect(jsonPath("$.content[0].nomeAluno").value("Plano histórico"))
                            .andExpect(jsonPath("$.content[0].responsavel").value(false))
                            .andExpect(jsonPath("$.content[0].disponivel").value(false))
                            .andExpect(jsonPath("$.content[0].lifecycle.manage").value(false))
                            .andExpect(jsonPath("$.content[0].lifecycle.execute").value(false))
                            .andExpect(jsonPath("$.content[0].link").doesNotExist())
                            .andExpect(jsonPath("$.content[0].estadoPedido").value("FECHADO"));
                    var doc = mapper.readTree("""
                        {"userProfile":{"name":"secret"},"plan":[{"day":"A","exercises":[
                        {"name":"Remada","sets":"3","reps":"10","notas":"secret","videoUrl":"secret"}]}]}
                        """);
                    session.persist(new PlanoDados(historical.getLink(),doc,null,"fixture"));
                    session.flush();
                    var hid = historical.getId();
                    assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> service.deletePlano(hid,reader.toString()));
                    assertTrue(plans.existsById(hid));
                    assertTrue(service.historicalTraining(reader,hid).isEmpty());
                    session.createNativeMutationQuery("""
                        update registos.legacy_plan_read r set recorded_by='R13-20261225-130323-041a6de9',
                        evidence=concat('R13 autovalidacao 0B45C86A135FE400E7CC2883237ED211D5A75872CC365D63908292AA81109A91 ',
                        encode(sha256(convert_to(cast(to_jsonb(p) as text),'UTF8')),'hex'),' ',
                        encode(sha256(convert_to(cast(to_jsonb(d) as text),'UTF8')),'hex'))
                        from registos.planos p join registos.plano_dados d on d.link=p.link
                        where r.plan_id=p.id and p.id=:id
                        """).setParameter("id",hid).executeUpdate();
                    mvc.perform(get("/api/v1/planos").principal(actor))
                            .andExpect(jsonPath("$.content[0].nomeAluno").value("private client"))
                            .andExpect(jsonPath("$.content[0].consultaHistorica").value(true))
                            .andExpect(jsonPath("$.content[0].responsavel").value(false));
                    var res = mvc.perform(get("/api/v1/planos/{id}/historico",hid).principal(actor))
                            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                            .andExpect(jsonPath("$[0].exercises[0].name").value("Remada"))
                            .andExpect(jsonPath("$[0].exercises[0].sets").value("3")).andReturn();
                    assertFalse(res.getResponse().getContentAsString().contains("secret"));
                    assertTrue(service.historicalTraining(new java.util.UUID(0,904),hid).isEmpty());
                    session.createNativeMutationQuery("update registos.legacy_plan_read set revoked_at=now()").executeUpdate();
                    assertTrue(service.historicalTraining(reader,hid).isEmpty());
                    assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> service.deletePlano(hid,reader.toString()));
                    session.createNativeMutationQuery("update registos.legacy_plan_read set revoked_at=null").executeUpdate();
                } catch (Exception ex) { throw new AssertionError(ex); }
                verify(storage,org.mockito.Mockito.times(2)).snapshots(java.util.List.of());
                var temp = new java.util.UUID(0, 903).toString();
                historical.setAlunoTempId("private:" + temp);
                session.flush();
                assertEquals(0, plans.findVisiblePlans(false,true,reader.toString(),null,null,page).getTotalElements());
                historical.setAlunoTempId(temp);
                session.flush();
                assertEquals(1, plans.findVisiblePlans(false,true,reader.toString(),null,null,page).getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false,true,new java.util.UUID(0,904).toString(),null,null,page).getTotalElements());
                historical.setContaAssociada(true);
                session.flush();
                assertEquals(0, plans.findVisiblePlans(false,true,reader.toString(),null,null,page).getTotalElements());
                historical.setContaAssociada(false);
                historical.setLink("changed");
                session.flush();
                assertEquals(0, plans.findVisiblePlans(false,true,reader.toString(),null,null,page).getTotalElements());
                historical.setLink("historical/private");
                session.flush();
                session.createNativeMutationQuery("update registos.legacy_plan_read set revoked_at=current_timestamp where reader_id=:id")
                        .setParameter("id",reader).executeUpdate();
                assertEquals(0, plans.findVisiblePlans(false,true,reader.toString(),null,null,page).getTotalElements());
                // Ownership is an explicit UUID change, never derived from a legacy read grant.
                session.createNativeMutationQuery("alter table auth.tb_users add column username text").executeUpdate();
                session.createNativeMutationQuery("""
                    create table registos.training_effective_access(plan_id uuid,source text,payment text,
                    access_state text,valid_until timestamptz,renew_at timestamptz)
                    """).executeUpdate();
                session.createNativeMutationQuery("""
                    insert into auth.tb_users(public_id,enabled,role,username) values
                    (gen_random_uuid(),true,'USER','active'),(gen_random_uuid(),true,'ESTAGIARIO','trainee'),
                    (gen_random_uuid(),false,'USER','disabled'),(gen_random_uuid(),true,'ADMIN','admin'),
                    (gen_random_uuid(),true,'ESPECIALISTA','coach'),(null,true,'USER','unknown')
                    """).executeUpdate();
                assertEquals(java.util.List.of("active","trainee"), plans.associationClients().stream()
                        .map(PlanoRepository.AssociationClient::getUsername).toList());
                historical.setEspecialista(reader.toString());
                session.flush();
                assertTrue(service.historicalTraining(reader,historical.getId()).isEmpty());
                assertEquals(0,plans.findVisiblePlans(false,true,new java.util.UUID(0,904).toString(),null,null,page).getTotalElements());
                assertEquals(0,plans.findVisiblePlans(false,false,reader.toString(),null,null,page).getTotalElements());
                try {
                    mvc.perform(get("/api/v1/planos").principal(actor))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.totalElements").value(1))
                            .andExpect(jsonPath("$.content[0].responsavel").value(true))
                            .andExpect(jsonPath("$.content[0].lifecycle.manage").value(true))
                            .andExpect(jsonPath("$.content[0].lifecycle.execute").value(false))
                            .andExpect(jsonPath("$.content[0].disponivel").value(false))
                            .andExpect(jsonPath("$.content[0].estadoPedido").value("FECHADO"))
                            .andExpect(jsonPath("$.content[0].clienteId").doesNotExist())
                            .andExpect(jsonPath("$.content[0].aprovadoEm").doesNotExist());
                } catch (Exception ex) { throw new AssertionError(ex); }
            });
            sessions.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var plans = repositories.getRepository(PlanoRepository.class);
                var page = org.springframework.data.domain.PageRequest.of(0, 10);
                assertEquals(0, plans.findVisiblePlans(false, false, "owner-id", null, null, page)
                        .getTotalElements());
                assertEquals(1, plans.findVisiblePlans(false, false, new java.util.UUID(0, 901).toString(), null, null, page)
                        .getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false, false, new java.util.UUID(0, 901).toString(), "outra", null, page)
                        .getTotalElements());
                assertEquals(1, plans.findVisiblePlans(false, true, "reviewer-id", null, null, page)
                        .getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false, true, "other-id", null, null, page)
                        .getTotalElements());
                assertEquals(0, plans.findVisiblePlans(true, false, "admin-id", null, null, page)
                        .getTotalElements());
                assertTrue(plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "alu", EstadoPlano.ATIVO, EstadoPedido.FINALIZADO).isEmpty());
                assertEquals(key, plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "aluno", EstadoPlano.ATIVO, EstadoPedido.FINALIZADO).orElseThrow().getLink());
                var storage = new PlanoDbStorage(repositories.getRepository(PlanoDadosRepository.class), mapper);
                assertEquals(key, plans.findForUpdate(plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "aluno", EstadoPlano.ATIVO, EstadoPedido.FINALIZADO).orElseThrow().getId()).orElseThrow().getLink());
                var plan = storage.loadForExecution(key).orElseThrow();
                assertEquals("Plano legado", plan.getSummary());
                assertNull(plan.getClinicalReview());
                plan.setClinicalReview(new TrainingPlanResponse.ClinicalReview(
                        "revisor", Instant.parse("2026-03-01T10:00:00Z"), "1"));
                storage.recordHistoricalReview(key, plan.getClinicalReview());
            });
            sessions.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var storage = new PlanoDbStorage(repositories.getRepository(PlanoDadosRepository.class), mapper);
                assertEquals("Plano legado", storage.load(key).orElseThrow().getSummary());
                assertEquals("revisor", storage.load(key).orElseThrow().getClinicalReview().reviewer());
            });
            var reviewer = java.util.UUID.randomUUID();
            var client = java.util.UUID.randomUUID();
            var approvalId = sessions.fromTransaction(session -> {
                var repos = new JpaRepositoryFactory(session);
                var plans = repos.getRepository(PlanoRepository.class);
                var db = new PlanoDbStorage(repos.getRepository(PlanoDadosRepository.class),mapper);
                session.createNativeMutationQuery("insert into auth.tb_users(public_id,enabled,role,username) values (:client,true,'USER','fixture-client')")
                        .setParameter("client",client).executeUpdate();
                var row = plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "aluno",EstadoPlano.ATIVO,EstadoPedido.FINALIZADO).orElseThrow();
                row.setClienteId(client);
                row.setNomeAluno(client.toString());
                row.setContaAssociada(true);
                row.setEspecialista(reviewer.toString());
                row.setDataInicio(java.time.LocalDate.now().minusDays(2));
                row.setDataFim(java.time.LocalDate.now().plusDays(2));
                db.recordHistoricalReview(key,new TrainingPlanResponse.ClinicalReview(reviewer.toString(),Instant.now().minusSeconds(1),
                        com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService.POLICY_VERSION));
                var service = new PlanoServiceImpl(plans,org.mapstruct.factory.Mappers.getMapper(com.aneto.registo_horas_service.planos.mapper.PlanoMapper.class),null,session);
                var auth = new TrainingExecutionAuthorization(service,db,new com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService());
                var specialist = new UsernamePasswordAuthenticationToken(reviewer.toString(),null,AuthorityUtils.createAuthorityList("ROLE_ESPECIALISTA"));
                specialist.setDetails(new VerifiedUsername("fixture-coach"));
                assertFalse(service.getByPlanoById(row.getId()).isDisponivel());
                new com.aneto.registo_horas_service.planos.controller.PlanoApprovalController(plans,auth,null)
                        .approve(row.getId(),client,specialist);
                return row.getId();
            });
            sessions.inTransaction(session -> {
                var repos = new JpaRepositoryFactory(session);
                var plans = repos.getRepository(PlanoRepository.class);
                var db = new PlanoDbStorage(repos.getRepository(PlanoDadosRepository.class),mapper);
                var service = new PlanoServiceImpl(plans,org.mapstruct.factory.Mappers.getMapper(com.aneto.registo_horas_service.planos.mapper.PlanoMapper.class),null,session);
                var auth = new TrainingExecutionAuthorization(service,db,new com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService());
                var owner = new UsernamePasswordAuthenticationToken(client.toString(),null,AuthorityUtils.createAuthorityList("ROLE_USER"));
                owner.setDetails(new VerifiedUsername("fixture-client"));
                var visible = auth.requirePlanRead(approvalId.toString(),owner);
                assertEquals(reviewer,visible.getAprovadoPor());
                assertNotNull(visible.getAprovadoEm());
                assertTrue(visible.isDisponivel());
                assertTrue(auth.eligibleSnapshot(visible,owner));
                plans.findById(approvalId).orElseThrow().setDataFim(java.time.LocalDate.now().minusDays(1));
                var expired = service.getByPlanoById(approvalId);
                assertFalse(expired.isDisponivel());
                assertFalse(auth.eligibleSnapshot(expired,owner));
                assertThrows(org.springframework.security.access.AccessDeniedException.class,
                        () -> service.deletePlano(approvalId, client.toString()));
                service.deletePlano(approvalId, reviewer.toString());
                session.flush();
                session.clear();
                assertTrue(plans.findById(approvalId).isEmpty());
                assertEquals(1L,session.createNativeQuery("select count(*) from registos.planos where id=:id and retirado_em is not null and aprovado_em is not null", Long.class)
                        .setParameter("id",approvalId).getSingleResult());
                assertEquals("Plano legado",db.load(key).orElseThrow().getSummary());
            });
        }
    }
}
