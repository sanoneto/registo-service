package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.CommercialPlanRepository;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import static org.junit.jupiter.api.Assertions.*;

class CommercialPlanLookupIT {
    @Test void restrictsResultsToAssociatedCommercialOwners() {
        String url = System.getProperty("rights.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/rights_test"));
        try (var factory = new Configuration().addAnnotatedClass(Plano.class)
                .setProperty("hibernate.connection.url",url)
                .setProperty("hibernate.connection.username","training_test")
                .setProperty("hibernate.connection.password","training_local_test").buildSessionFactory();
             var session = factory.openSession()) {
            var tx = session.beginTransaction();
            try {
                session.doWork(c -> {
                    try (var st = c.createStatement()) {
                        st.execute("""
                            CREATE SCHEMA registos;
                            CREATE SCHEMA auth;
                            CREATE TABLE auth.tb_users(public_id uuid, username text, enabled boolean, role text);
                            CREATE TABLE registos.planos(id uuid DEFAULT gen_random_uuid(), cliente_id uuid,
                                nome_aluno text, conta_associada boolean, retirado_em timestamptz, data_update timestamptz);
                            CREATE TABLE registos.training_effective_access(plan_id uuid,source text,access_state text,valid_until timestamptz);
                            INSERT INTO auth.tb_users VALUES (gen_random_uuid(),'qa',true,'USER'),
                                (gen_random_uuid(),'qa2',false,'USER'),(gen_random_uuid(),'admin',true,'ADMIN');
                            INSERT INTO registos.planos(cliente_id,nome_aluno,conta_associada,retirado_em)
                              SELECT public_id,public_id::text,true,null FROM auth.tb_users;
                            INSERT INTO registos.planos(cliente_id,nome_aluno,conta_associada,retirado_em)
                              SELECT public_id,username,false,null::timestamptz FROM auth.tb_users UNION ALL
                              SELECT public_id,'other',true,null FROM auth.tb_users UNION ALL
                              SELECT public_id,username,true,now() FROM auth.tb_users;
                            """);
                    }
                });
                var repo = new JpaRepositoryFactory(session).getRepository(CommercialPlanRepository.class);
                for (String excluded : new String[]{"qa2","admin","%","q","_"})
                    assertTrue(repo.findCommercialPlans(excluded).isEmpty());
                var rows = repo.findCommercialPlans("qa");
                assertEquals(1,rows.size());
                assertEquals("UNLINKED",rows.getFirst().getState());
                session.createNativeMutationQuery("insert into registos.training_effective_access values (:id,'MANUAL','ACTIVE',now()-interval '1 day')")
                        .setParameter("id",rows.getFirst().getId()).executeUpdate();
                assertEquals("EXPIRED",repo.findCommercialPlans("qa").getFirst().getState());
            } finally { tx.rollback(); }
        }
    }
}
