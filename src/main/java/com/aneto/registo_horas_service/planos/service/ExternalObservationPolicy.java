package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.Recovery;
import com.aneto.registo_horas_service.planos.dto.request.PrescriptionIntake.*;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;

@Component
@Profile({"(dev | fitness-lab) & !prod & !production", "(prod | production) & !dev & !test & !fitness-lab & !cert47"})
@ConditionalOnProperty(prefix="training.prescription", name={"external-observations","fitness-controlled"}, havingValue="true")
final class ExternalObservationPolicy {
    static final String VERSION = "external-entry-dev-1";
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    // Only the synchronous transaction that checked eligibility before its own insert.
    private record Reservation(String subject, String actor, String id) {}
    private static final ThreadLocal<Reservation> CURRENT = new ThreadLocal<>();
    static <T> T generate(String subject, String actor, String id, java.util.function.Supplier<T> action) {
        if (CURRENT.get()!=null) throw FitnessRoutes.denied("EXTERNAL_NESTED_REQUEST");
        CURRENT.set(new Reservation(subject, actor, id));
        try { return action.get(); } finally { CURRENT.remove(); }
    }
    static boolean reserved(String subject, String actor, String id) {
        var current = CURRENT.get();
        return current!=null && current.subject.equals(subject) && current.actor.equals(actor)
                && (id==null || current.id.equals(id));
    }

    static void validateScope(UserProfileRequest profile, String owner, ExternalEvidence evidence) {
        if (!FitnessScope.active() || profile.privateRecipient() || owner == null || !owner.equals(evidence.subject())
                || !owner.equals(profile.getStudentUsername()) || !Objects.equals(profile.getExerciseHistory(), evidence.experience())
                || profile.getCommercialGoal()!=null || Boolean.TRUE.equals(profile.getMaintenance())
                || !Integer.valueOf(3).equals(profile.getFrequencyPerWeek())
                || profile.getPrescriptionIntake().recovery()!=Recovery.NORMAL
                || !"nasm_hipertrofia".equals(profile.getProtocol()))
            throw FitnessRoutes.denied("EXTERNAL_SCOPE_INVALID");
    }

    RecoveryPolicy.Assessment assess(InitialAssessment assessment, Instant now, boolean hasHistory) {
        if (hasHistory) throw FitnessRoutes.denied("INITIAL_ASSESSMENT_NOT_APPLICABLE");
        var e = assessment.external();
        if (!assessment.validOn(now.atZone(LISBON).toLocalDate()) || !e.personallyObserved()
                || !e.completeRecord() || !text(e.experienceBasis()) || e.sessions()==null || e.sessions().size()!=2)
            throw FitnessRoutes.denied("EXTERNAL_INCOMPLETE");
        for (var s : e.sessions()) {
            if (s==null || s.finishedAt()==null || !s.finishedAt().isAfter(now.minus(Duration.ofDays(28)))
                    || s.finishedAt().isAfter(now) || s.finishedAt().atZone(LISBON).toLocalDate().isAfter(assessment.observedOn())
                    || s.reference()==null || !s.reference().matches("[A-Za-z0-9_-]{3,48}") || !text(s.technicalEvidence())
                    || s.sets()<1 || s.sets()>500 || s.peakRpe()<1 || s.peakRpe()>10
                    || s.minimumRir()<0 || s.minimumRir()>10 || s.fatigue()<1 || s.fatigue()>5
                    || s.sleepQuality()<1 || s.sleepQuality()>5 || s.soreness()==null || s.soreness()<0 || s.soreness()>5)
                throw FitnessRoutes.denied("EXTERNAL_INCOMPLETE");
            if (!s.controlled() || !s.tolerated() || !s.completed() || !s.symptomFree() || !s.unrestricted()
                    || s.peakRpe()>=8 || s.minimumRir()<=2 || s.fatigue()>=4 || s.sleepQuality()<=2 || s.soreness()>=4)
                throw FitnessRoutes.denied("EXTERNAL_REVIEW_REQUIRED");
        }
        var a=e.sessions().getFirst();
        var b=e.sessions().getLast();
        if (a.reference().equalsIgnoreCase(b.reference()) || Duration.between(a.finishedAt(),b.finishedAt()).toHours()<24
                || !b.finishedAt().isAfter(now.minus(Duration.ofDays(7))))
            throw FitnessRoutes.denied("EXTERNAL_DATES_INVALID");
        boolean bothRecent=a.finishedAt().isAfter(now.minus(Duration.ofDays(7)));
        Integer previous=!bothRecent && a.finishedAt().isAfter(now.minus(Duration.ofDays(14))) ? a.sets() : null;
        var decision=RecoveryPolicy.classify(false,false,false,0,Duration.between(b.finishedAt(),now).toHours(),
                null,previous,b.sets()+(bothRecent?a.sets():0),Map.of(),!e.stablePerformance());
        if (decision.state()!=RecoveryPolicy.State.READY) throw FitnessRoutes.denied("EXTERNAL_REVIEW_REQUIRED");
        return decision;
    }

    private static boolean text(String s) {
        return s!=null && s.strip().length()>=12 && s.length()<=300 && s.chars().noneMatch(Character::isISOControl);
    }
}
