package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import java.sql.DriverManager;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class EligibilityRevisionIT {
    public static void main(String[] args) throws Exception {
        new EligibilityRevisionIT().acceptsOnlyAuditedExtensions();
        System.out.println("PASS: synthetic PostgreSQL revision chain 2 -> 4 -> 6");
    }

    @Test void acceptsOnlyAuditedExtensions() throws Exception {
        String url = "jdbc:postgresql://127.0.0.1:5432/eligibility_fixture";
        String user = "eligibility_fixture";
        String password = System.getenv("ELIGIBILITY_FIXTURE_PASSWORD");
        assertNotNull(password);
        try (var connection = DriverManager.getConnection(url,user,password); var sql=connection.createStatement()) {
            try(var r=sql.executeQuery("select current_database(), current_user, to_regnamespace('registos') is null")){
                assertTrue(r.next());
                assertEquals(user,r.getString(1));
                assertEquals(user,r.getString(2));
                assertTrue(r.getBoolean(3));
            }
            sql.execute("create schema registos");
            sql.execute("create table registos.exercises(id bigint primary key,name text,video_url text,category text,subcategory text,clinical_indications text)");
            sql.execute("insert into registos.exercises values(9001,'Synthetic','fixture.mp4',null,null,null)");
            try(var migration=getClass().getResourceAsStream("/db/migration/V5__add_exercise_catalog_metadata.sql")){
                sql.execute(new String(migration.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        try(var sessions=new Configuration().addAnnotatedClass(Exercises.class)
                .addAnnotatedClass(ExerciseCatalogMetadata.class).addAnnotatedClass(ExerciseCatalogChange.class)
                .setProperty("hibernate.connection.url",url).setProperty("hibernate.connection.username",user)
                .setProperty("hibernate.connection.password",password).buildSessionFactory()){
            for(int step=0;step<3;step++){
                int index=step;
                sessions.inTransaction(session->{
                    var factory=new JpaRepositoryFactory(session);
                    var metadata=factory.getRepository(ExerciseCatalogMetadataRepository.class);
                    var changes=factory.getRepository(ExerciseCatalogChangeRepository.class);
                    var api=new ExerciseMetadataService(factory.getRepository(ExerciseRepository.class),metadata,changes,PhaseLevelTest.JSON);
                    var policy=new CatalogueRevisionCompatibility(changes, PhaseLevelTest.JSON);
                    var proposal=PhaseLevelTest.fixture(index!=0);
                    if(index==2){
                        ObjectNode data=PhaseLevelTest.JSON.valueToTree(proposal);
                        data.withArray("eligibilityExtensions").addObject().put("phase","POWER").put("level","HIGH");
                        data.withArray("restrictions").addObject().put("conditionCode","SYNTHETIC_PAIN")
                                .put("action","EXCLUDE").put("rationale","Synthetic restriction");
                        proposal=PhaseLevelTest.JSON.convertValue(data,ExerciseMetadata.class);
                    }
                    var draft=api.propose(9001,api.detail(9001).revision(),proposal,Set.of(),
                            ExerciseMetadataService.ProposalSource.MANUAL,"Synthetic proposal","fixture");
                    assertFalse(policy.accepts(metadata.findById(9001L).orElseThrow(),2));
                    api.review(9001,draft.revision(),ExerciseCatalogMetadata.State.VERIFIED,"Synthetic review","fixture-reviewer");
                });
                sessions.inTransaction(session->{
                    var factory=new JpaRepositoryFactory(session);
                    var current=factory.getRepository(ExerciseCatalogMetadataRepository.class).findById(9001L).orElseThrow();
                    var policy=new CatalogueRevisionCompatibility(factory.getRepository(ExerciseCatalogChangeRepository.class),PhaseLevelTest.JSON);
                    assertEquals(2*index+2,current.getRevision());
                    assertEquals(index<2,policy.accepts(current,2));
                    assertFalse(policy.accepts(current,1));
                    if(index==2)assertFalse(policy.accepts(current,4));
                });
            }
        }
    }
}
