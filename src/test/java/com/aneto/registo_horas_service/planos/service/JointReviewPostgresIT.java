package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.controller.ExerciseAssociationController;
import com.aneto.registo_horas_service.planos.controller.ExerciseAssociationController.Change;
import com.aneto.registo_horas_service.planos.service.JointReviewService.*;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JOINT_TEMP_PORT", matches="[0-9]+")
class JointReviewPostgresIT {
 @Configuration
 @EnableTransactionManagement
 @EnableJpaRepositories(basePackageClasses=ExerciseRepository.class, excludeFilters=@ComponentScan.Filter(type=FilterType.REGEX,pattern=".*repository\\.(?!Exercise(?!History)).*"))
 @Import({ExerciseAssociationController.class,PrescriptionCatalogueGuard.class,CatalogueRevisionCompatibility.class,JointReviewService.class,ExerciseMetadataService.class,ExerciseVideoReviewService.class})
 static class Config {
  @Bean DriverManagerDataSource dataSource(){
    return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"+System.getenv("JOINT_TEMP_PORT")+"/joint_disposable","joint_test",System.getenv("POSTGRES_PASSWORD"));
  }
  @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(){
   var f=new LocalContainerEntityManagerFactoryBean();
   f.setDataSource(dataSource());
   f.setPackagesToScan("com.aneto.registo_horas_service.planos.modelos");
   f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
   f.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","none","hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
   return f;
  }
  @Bean JpaTransactionManager transactionManager(jakarta.persistence.EntityManagerFactory f){return new JpaTransactionManager(f);}
  @Bean ObjectMapper json(){return new ObjectMapper().findAndRegisterModules();}
  @Bean jakarta.validation.Validator validator(){return jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();}
  @Bean ExerciseVideoService videoCache(){return org.mockito.Mockito.mock(ExerciseVideoService.class);}
  @Bean TrainingExecutionAuthorization authorization(){return new TrainingExecutionAuthorization(null,null,null);}
 }
 @Test void rehearsal() {
  try(var ctx=new AnnotationConfigApplicationContext()){
   ctx.getEnvironment().setActiveProfiles("test");
   ctx.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("test",Map.of(
    "training.catalog.dev-batch","true","r2.video-base-url","https://cdn.liveproact.com")));
   ctx.register(Config.class);ctx.refresh();
   var db=new JdbcTemplate(ctx.getBean(DriverManagerDataSource.class));
   assertEquals("joint_disposable",db.queryForObject("select current_database()",String.class));
   var svc=ctx.getBean(JointReviewService.class);
   var actor=UUID.randomUUID().toString();
   var auth=new UsernamePasswordAuthenticationToken(actor,null,List.of(new SimpleGrantedAuthority("ROLE_ESPECIALISTA")));
   auth.setDetails(new VerifiedUsername("isolated-test"));
   var cards=svc.queue(auth);
   assertEquals(7,cards.size());
   for(var c:cards)assertNull(c.blocker(),c.spec().name());
   var items=cards.stream().map(c->new Selection(c.spec().id(),c.version(),c.videoRevision())).toList();
   var stale=new ArrayList<>(items);
   stale.set(6,new Selection(130,items.get(6).version(),999L));
   assertThrows(ResponseStatusException.class,()->svc.approve(new Decision(true,stale),auth));
   for(String table:List.of("exercise_video_review","exercise_catalog_change"))
     assertEquals(0,db.queryForObject("select count(*) from registos."+table,Integer.class));
   assertEquals(7,db.queryForObject("select count(*) from registos.exercise_catalog_metadata where revision=0",Integer.class));
   var decision=new Decision(true,items);
   assertEquals(7,svc.approve(decision,auth).size());
   assertThrows(ResponseStatusException.class,()->svc.approve(decision,auth));
   assertEquals(7,db.queryForObject("""
    select count(distinct m.exercise_id) from registos.exercise_catalog_metadata m
    join registos.exercise_video_review v using(exercise_id)
    join registos.exercise_catalog_change c using(exercise_id)
    where m.state='VERIFIED' and m.revision=2 and c.actor=? and c.action='VERIFIED'
    and c.changed_at is not null and c.snapshot->>'approvedProposalRevision'='1'
    and v.state='CONTENT_VERIFIED' and v.reviewer=c.actor and v.observed_at is not null
    and v.evidence like '%SHA256%' and c.detail like '%' || v.evidence || '%'
    """,Integer.class,actor));
   assertEquals(14,db.queryForObject("select count(*) from registos.exercise_catalog_change",Integer.class));
   var binder=ctx.getBean(ExerciseAssociationController.class);
   var old=ctx.getBean(ExerciseVideoReviewService.class).status(58);
   for(String bad:List.of("https://example.invalid/x.mp4","exercicios/../a.mp4","exercicios/x.mp4?token=bad","exercicios/%2fa.mp4","https://youtu.be/abcd"))
     assertThrows(ResponseStatusException.class,()->binder.bind(58,new Change(old.referenceHash(),old.revision(),bad,"test"),auth));
   var change=new Change(old.referenceHash(),old.revision(),"exercicios/synthetic.mp4","isolated");
   assertEquals(ExerciseVideoReview.State.PENDING,binder.bind(58,change,auth).state());
   assertThrows(ResponseStatusException.class,()->binder.bind(58,change,auth));
   assertEquals("exercicios/Elevacao-Lateral.mp4",db.queryForObject("select snapshot->>'previous' from registos.exercise_catalog_change where action='VIDEO_ASSOCIATION'",String.class));
   assertEquals(7,db.queryForObject("select count(*) from registos.exercise_catalog_metadata where revision=2 and state='VERIFIED'",Integer.class));
  }
 }
}
