package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.BodyAssessment;
import com.aneto.registo_horas_service.planos.dto.request.BodyAssessment.*;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class BodyTimeline {
    public enum Condition { UNKNOWN, STANDARD, DIFFERENT }
    public record Goal(String code, double target, LocalDate deadline) {}
    public record Submission(BodyAssessment assessment, String device, Condition condition, Goal goal) {}
    public record Point(Reading reading, boolean professional, String device, Condition condition, Goal goal) {}
    public record Workout(UUID plan, String day, LocalDate date, String completion, long sets, Integer reps, Double effort, Integer fatigue) {}
    public record Timeline(List<Point> points,List<Workout> sessions,int duplicates) {}
    private final BodyMeasurementRepository repo;
    private final PlanoRepository records;
    private final PlanoService plans;
    private final TrainingExecutionAuthorization auth;
    private final TrainingHistoryService history;
    private final PlanoDbStorage storage;
    private final ObjectMapper json;

    private UUID authorize(UUID subject, Authentication actor) {
        var id = UUID.fromString(auth.requireIdentity(actor));
        if (!id.equals(subject) && (!auth.hasRole(actor,"ESPECIALISTA")
                || !plans.canPrescribeFor(subject.toString(), id.toString()))) throw auth.inaccessiblePlan();
        return id;
    }

    static String digest(Reading r) {
        var values = new TreeMap<String,Double>();
        for (var entry : r.entries()) values.put(entry.code(),entry.value());
        var canonical = r.date()+"|"+r.method()+"|"+values+"|"+new TreeSet<>(r.observations());
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    String guidance(UUID subject, Authentication actor, BodyAssessment report, List<Session> sessions, boolean reduced) {
        UUID id=UUID.fromString(auth.requireIdentity(actor));
        if(!subject.equals(id)&&(!auth.hasRole(actor,"ESPECIALISTA")||!plans.canPrescribeFor(subject.toString(),id.toString())))return "";
        var points=repo.visible(subject,id).stream().map(this::decode)
                .sorted(Comparator.comparing((Point p)->p.reading().date()).reversed()).toList();
        if(report.readings().getFirst().date()==null || points.size()<2 || !digest(points.getFirst().reading()).equals(digest(report.readings().getFirst())))return "";
        return interpret(points.getFirst(),points.get(1),sessions,reduced);
    }

    private Point decode(com.aneto.registo_horas_service.planos.modelos.BodyMeasurement row) {
        try {return json.readValue(row.getReport(),Point.class);}
        catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("Avaliação ilegível.");}
    }

    static String interpret(Point now,Point before,List<Session> sessions,boolean reduced) {
        if(!now.professional() || !before.professional() || !now.reading().date().isAfter(before.reading().date())
                || now.condition()!=Condition.STANDARD || before.condition()!=Condition.STANDARD
                || now.reading().method()==Method.UNKNOWN || now.reading().method()!=before.reading().method()
                || now.device().isBlank() || !now.device().equalsIgnoreCase(before.device()))
            return " · Comparabilidade das medições por confirmar. Não inferir progressão.";
        var recent=sessions.stream().filter(s->!s.performedAt().atZone(ZoneId.of("Europe/Lisbon")).toLocalDate()
                .isBefore(before.reading().date())).toList();
        for(String code:List.of("grip","sit","balance")){
            var last=now.reading().entries().stream().filter(e->code.equals(e.code())).findFirst();
            var prior=before.reading().entries().stream().filter(e->code.equals(e.code())).findFirst();
            if(last.isEmpty()||prior.isEmpty()||last.get().value()>=prior.get().value())continue;
            boolean limited=reduced||recent.stream().anyMatch(s->s.details().completion()==com.aneto.registo_horas_service.planos.dto.TrainingHistory.Completion.INCOMPLETE
                    ||s.details().sets().stream().anyMatch(o->Boolean.FALSE.equals(o.observation().tolerated())));
            return limited?" · Resultado funcional inferior e recuperação ou execução limitada. Reavaliar a tolerância antes de progredir."
                    :" · Resultado funcional inferior. Confirmar a repetibilidade com o especialista antes de interpretar a diferença.";
        }
        return " · Avaliações comparáveis. A progressão depende do desempenho, da tolerância e da recuperação.";
    }

    @Transactional
    public int save(UUID subject, Authentication actor, Submission input) {
        var id = authorize(subject,actor);
        if (input == null || input.assessment()==null || input.condition()==null || input.device()==null
                || !input.device().matches("[A-Za-z0-9 ._-]{0,40}")) throw new IllegalArgumentException("Confirme o equipamento.");
        var assessment = input.assessment();
        assessment.validate();
        if (assessment.professionalConfirmed() && !auth.hasRole(actor,"ESPECIALISTA")) throw auth.inaccessiblePlan();
        boolean first=true;
        int added=0;
        for(var r:assessment.readings()) {
            if(r.date()==null) throw new IllegalArgumentException("Indique a data da medição.");
            var goal=first?input.goal():null;
            if(goal!=null && (goal.deadline()==null || !goal.deadline().isAfter(r.date())
                    || !BodyAssessment.validTarget(goal.code(),goal.target())
                    || r.entries().stream().noneMatch(e->e.code().equals(goal.code()))))
                throw new IllegalArgumentException("Confirme a meta, a data e o indicador.");
            var point=new Point(r,assessment.professionalConfirmed(),input.device().strip(),input.condition(),goal);
            try {
                added+=repo.append(UUID.randomUUID(),subject,id,r.date(),json.writeValueAsString(point),digest(r));
            } catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("Avaliação inválida.");}
            first=false;
        }
        return added;
    }

    @Transactional(readOnly=true)
    public Timeline read(UUID subject, Authentication actor) {
        var id=authorize(subject,actor);
        var points=new LinkedHashMap<String,Point>();
        var sessions=new ArrayList<Workout>();
        int duplicates=0;
        for(var row:repo.visible(subject,id)){
            var p=decode(row);
            if(points.putIfAbsent(digest(p.reading()),p)!=null)duplicates++;
        }
        for(var p:records.findByNomeAlunoAndContaAssociadaTrueOrderByDataCreateDesc(subject.toString())){
            if(!subject.equals(id)&&!id.toString().equals(p.getEspecialista()))continue;
            var access=auth.loadPlan(p.getId(),false);
            if(!subject.toString().equals(access.getNomeAluno())||!access.isContaAssociada())continue;
            if(subject.equals(id)) {
                if (!access.isDisponivel()) continue;
                auth.requireOwner(access,actor);
            }
            else if(!auth.isAssignedSpecialist(access,actor))continue;
            var assessment=storage.load(p.getLink()).map(t->t.getUserProfile()).map(u->u.getBodyAssessment()).orElse(null);
            if(assessment!=null)for(var r:assessment.readings()){
                if(r.date()==null)continue;
                if(points.putIfAbsent(digest(r),new Point(r,assessment.professionalConfirmed(),"",Condition.UNKNOWN,null))!=null)duplicates++;
            }
            for(var s:history.history(p.getId(),actor)) sessions.add(workout(s));
        }
        sessions.sort(Comparator.comparing(Workout::date));
        return new Timeline(points.values().stream().sorted(Comparator.comparing((Point p)->p.reading().date())).toList(),sessions,duplicates);
    }

    static Workout workout(Session s){
        var d=s.details();
        var done=d.sets().stream().map(x->x.observation()).filter(o->Boolean.TRUE.equals(o.completed())).toList();
        var effort=done.stream().map(o->o.rpe()).filter(Objects::nonNull).mapToInt(Integer::intValue).average();
        return new Workout(s.planId(),s.day(),s.performedAt().atZone(ZoneId.of("Europe/Lisbon")).toLocalDate(),
                d.completion().name(),done.size(),done.stream().map(o->o.actualReps()).filter(Objects::nonNull).reduce(Integer::sum).orElse(null),
                effort.isPresent()?effort.getAsDouble():null,d.checkIn()==null?null:d.checkIn().fatigue());
    }
}
