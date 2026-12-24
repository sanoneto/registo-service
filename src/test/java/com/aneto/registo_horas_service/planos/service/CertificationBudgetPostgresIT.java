package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.TrainingAiDailyQuota;
import com.aneto.registo_horas_service.planos.repository.TrainingAiQuotaRepository;
import org.flywaydb.core.Flyway;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CertificationBudgetPostgresIT {
    @Test
    void certificationBudget() throws Exception {
        String url=System.getProperty("catalog.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/exercise_catalog_test"));
        try(var db=database(url).buildSessionFactory(); var workers=Executors.newFixedThreadPool(6)){
            var ready=new CyclicBarrier(6);
            Callable<Integer> attempt=()->{
                ready.await(10,TimeUnit.SECONDS);
                try { campaign(db); return 1; }
                catch(TrainingAiQuotaService.LimitReached denied){return 0;}
            };
            int accepted=0;
            for(var result:workers.invokeAll(java.util.Collections.nCopies(6,attempt))) accepted+=result.get();
            assertEquals(3,accepted);
        }
        try(var db=database(url).buildSessionFactory()){
            assertThrows(TrainingAiQuotaService.LimitReached.class,()->campaign(db));
        }
    }

    private static void campaign(org.hibernate.SessionFactory db){
        db.inTransaction(session -> new TrainingAiQuotaService(
            new JpaRepositoryFactory(session).getRepository(TrainingAiQuotaRepository.class),
            mock(TrainingExecutionAuthorization.class),mock(PlanoService.class),3,36000).reserveCampaign());
    }

    @Test
    void financialFlow() throws Exception {
        flow("finance_test",false);
    }

    @Test
    void sequence() throws Exception {
        flow("sequence_test",true);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="PROACT_CERT47",matches="cert47-dev")
    void realGemini() throws Exception {
        flow("cert47_live_dev",true);
    }

    private void flow(String databaseName,boolean success) throws Exception {
        String url=System.getProperty("catalog.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/exercise_catalog_test"));
        url=url.replace("/exercise_catalog_test","/"+databaseName);
        try(var db=database(url).buildSessionFactory();var executor=Executors.newSingleThreadExecutor()){
            var auth=mock(TrainingExecutionAuthorization.class);
            org.mockito.Mockito.when(auth.requireIdentity(org.mockito.ArgumentMatchers.any())).thenReturn(UUID.randomUUID().toString());
            var quota=new TrainingAiQuotaService(null,auth,null,3,36000){
                private void tx(java.util.function.Consumer<TrainingAiQuotaService> f){
                    db.inTransaction(s->f.accept(new TrainingAiQuotaService(
                        new JpaRepositoryFactory(s).getRepository(TrainingAiQuotaRepository.class),auth,null,3,36000)));
                }
                public void reserveFinancial(UUID id,int input,int output){tx(q->q.reserveFinancial(id,input,output));}
                public void reconcile(UUID id,String status,Integer input,Integer output,long ms){
                    tx(q->q.reconcile(id,status,input,output,ms));
                }
            };
            if(success){
                new ControlledAiPersonalizationTest().commercialSequence(quota,databaseName.equals("cert47_live_dev"));
                try(var c=java.sql.DriverManager.getConnection(url,"training_test","training_local_test");
                    var st=c.createStatement();
                    var rs=st.executeQuery("select count(*),sum(actual_nusd),sum(reserved_nusd) from registos.cert47_ai_attempt where status='SETTLED'")){
                    assertTrue(rs.next());assertEquals(3,rs.getInt(1));
                    assertTrue(rs.getLong(2)>0 && rs.getLong(2)<=rs.getLong(3) && rs.getLong(3)<=100000000);
                }
                return;
            }
            var json=new com.fasterxml.jackson.databind.ObjectMapper();
            var sim=new CommercialSimulation(quota,json);
            var offer=new com.aneto.registo_horas_service.planos.dto.AiPersonalization.Offer(
                "v1",null,null,2,true,java.util.List.of());
            var id=UUID.randomUUID();
            assertThrows(TrainingAiQuotaService.LimitReached.class,()->quota.reserveFinancial(id,10001,1));
            assertThrows(TrainingAiQuotaService.LimitReached.class,()->quota.reserveFinancial(id,1,2001));
            var ok=sim.commercial(id,()->sim.send(offer,1200,1500,executor));
            assertEquals(2,ok.advice().messages().size());
            assertFalse(sim.active());
            assertThrows(TrainingAiQuotaService.LimitReached.class,()->sim.commercial(id,()->sim.send(offer,1200,1500,executor)));
            assertThrows(IllegalStateException.class,()->sim.commercial(UUID.randomUUID(),()->sim.send(offer,1,1500,executor)));
            var block=new CountDownLatch(1);
            executor.submit(()->{block.await(5,TimeUnit.SECONDS);return null;});
            var timed=UUID.randomUUID();
            try{
                assertThrows(IllegalStateException.class,()->sim.commercial(timed,()->sim.send(offer,1200,10,executor)));
            } finally { block.countDown(); }
            assertThrows(TrainingAiQuotaService.LimitReached.class,()->sim.commercial(UUID.randomUUID(),()->sim.send(offer,1200,1500,executor)));
            assertFalse(sim.active());
            try(var c=java.sql.DriverManager.getConnection(url,"training_test","training_local_test");
                var st=c.createStatement();
                var rs=st.executeQuery("select count(*), count(actual_nusd),sum(coalesce(actual_nusd,reserved_nusd)), count(*) filter(where status='TIMEOUT'),count(*) filter(where status='FAILED') from registos.cert47_ai_attempt")){
                assertTrue(rs.next());assertEquals(3,rs.getInt(1));assertEquals(1,rs.getInt(2));
                assertTrue(rs.getLong(3)<=100000000);assertEquals(1,rs.getInt(4));assertEquals(1,rs.getInt(5));
            }
            quota.reconcile(timed,"TIMEOUT",10,2,20);
            assertThrows(TrainingAiQuotaService.LimitReached.class,()->quota.reconcile(timed,"TIMEOUT",10,2,20));
        }
    }

    private static Configuration database(String url) {
        return new Configuration().addAnnotatedClass(TrainingAiDailyQuota.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "training_test")
                .setProperty("hibernate.connection.password", "training_local_test");
    }

}
