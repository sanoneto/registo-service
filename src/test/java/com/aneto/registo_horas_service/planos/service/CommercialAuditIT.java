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
import org.hibernate.cfg.Configuration;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import java.sql.DriverManager;

class CommercialAuditIT {
    @Test void commitsWholeBatchWithoutUpdatingAudit() throws Exception {
        int port = Integer.parseInt(System.getenv("AUDIT_FIXTURE_PORT"));
        String url="jdbc:postgresql://127.0.0.1:"+port+"/audit_fixture";
        String password=Objects.requireNonNull(System.getenv("AUDIT_FIXTURE_PASSWORD"));
        var mapper=new ObjectMapper().findAndRegisterModules();
        var specs=mapper.readValue(getClass().getResourceAsStream("/catalog-evidence-v1.json"),Evidence[].class);
        try(var c=DriverManager.getConnection(url,"postgres",password);var sql=c.createStatement()){
            sql.execute("create schema registos");
            sql.execute("create table registos.exercises(id bigint primary key,name text,video_url text,category text,subcategory text,clinical_indications text,archived boolean default false)");
            try(var insert=c.prepareStatement("insert into registos.exercises(id,name,video_url,category,subcategory) values(?,?,?,?,?)")){
                for(var s:specs){
                    insert.setLong(1,s.id());insert.setString(2,s.name());insert.setString(3,s.reference());
                    insert.setString(4,s.category());insert.setString(5,s.subcategory());insert.executeUpdate();
                }
            }
            for(String file:List.of("V5__add_exercise_catalog_metadata","V7__track_exercise_video_review")){
                try(var in=getClass().getResourceAsStream("/db/migration/"+file+".sql")){
                    sql.execute(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).split("-- Observations")[0]);
                }
            }
            sql.execute("create role audit_writer; grant audit_writer to postgres; grant usage on schema registos to audit_writer; grant select on all tables in schema registos to audit_writer; grant update(video_url) on registos.exercises to audit_writer; grant insert,update on registos.exercise_catalog_metadata to audit_writer; grant insert on registos.exercise_catalog_change,registos.exercise_video_review to audit_writer; grant usage on all sequences in schema registos to audit_writer");
        }
        String user=UUID.randomUUID().toString();
        try(var sf=new Configuration().addAnnotatedClass(Exercises.class).addAnnotatedClass(ExerciseCatalogMetadata.class)
                .addAnnotatedClass(ExerciseCatalogChange.class).addAnnotatedClass(ExerciseVideoReview.class)
                .setProperty("hibernate.connection.url",url).setProperty("hibernate.connection.username","postgres")
                .setProperty("hibernate.connection.password",password).buildSessionFactory()){
            sf.inTransaction(session->{
                session.createNativeMutationQuery("set local role audit_writer").executeUpdate();
                var f=new JpaRepositoryFactory(session);
                var ex=f.getRepository(ExerciseRepository.class);
                var catalog=new ExerciseMetadataService(ex,f.getRepository(ExerciseCatalogMetadataRepository.class),f.getRepository(ExerciseCatalogChangeRepository.class),mapper);
                var videos=new ExerciseVideoReviewService(ex,f.getRepository(ExerciseVideoReviewRepository.class));
                var auth=mock(TrainingExecutionAuthorization.class);
                var actor=mock(Authentication.class);
                when(auth.requireIdentity(actor)).thenReturn(user);
                CommercialReviewController api; try {api=new CommercialReviewController(auth,catalog,videos,ex,jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator(),"https://cdn.liveproact.com",mapper);} catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
                var items=api.queue(actor).stream().map(c->new Item(c.proposal().id(),c.proposal().evidence(),c.videoRevision())).toList();
                assertEquals(20,api.approve(new Decision(true,items),actor).size());
            });
        }
        try(var c=DriverManager.getConnection(url,"postgres",password);
            var q=c.prepareStatement("select count(*),count(distinct a.exercise_id) from registos.exercise_catalog_change a join registos.exercise_video_review v using(exercise_id) join registos.exercise_catalog_metadata m using(exercise_id) where a.actor=? and a.actor=v.reviewer and a.snapshot is not null and a.detail like '%SHA256%' and v.state='CONTENT_VERIFIED' and m.state='VERIFIED'")){
            q.setString(1,user);
            try(var r=q.executeQuery()){assertTrue(r.next());assertEquals(20,r.getInt(1));assertEquals(20,r.getInt(2));}
        }
    }
}

