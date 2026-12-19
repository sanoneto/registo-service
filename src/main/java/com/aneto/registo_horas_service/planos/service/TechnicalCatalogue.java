package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.util.stream.Collectors;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;

@Component
@Profile("dev & !prod & !production")
@RequiredArgsConstructor
public class TechnicalCatalogue {
    private final ExerciseClassificationProposalRepository proposals;
    private final ExerciseRepository exercises;
    private final jakarta.validation.Validator validator;
    private static final long TECH = 1L << 51;

    static boolean inferred(long revision) { return revision >= TECH; }

    // Proposals only. Never replace a live decision, including a rejection.
    private Map<Long,JsonNode> imported=Map.of();
    void loadEvidence() throws java.io.IOException {
        try(var stream=getClass().getResourceAsStream("/catalog-technical-v1.json")){
            var index=new HashMap<Long,JsonNode>();
            for(var item:JSON.readTree(stream)){
                if(index.put(item.required("id").asLong(),item)!=null)throw new java.io.IOException("Duplicate evidence");
            }
            imported=Map.copyOf(index);
        }
    }

    private JsonNode evidence(Exercises e,JsonNode live){
        if(live!=null)return live.isNull()?null:live;
        var item=imported.get(e.getId());
        if(item==null || !Objects.equals(e.getName(),item.path("name").asText(null))
                || !Objects.equals(e.getCategory(),item.path("category").asText(null))
                || !Objects.equals(e.getSubcategory(),item.path("subcategory").asText(null))
                || !Objects.equals(e.getClinicalIndications(),item.path("tags").asText(null)))return null;
        return item.get("proposal");
    }

    Map<Long,JsonNode> latest() {
        return proposals.latestDecisions().stream().collect(Collectors.toMap(
                ExerciseClassificationProposal::getExerciseId,p->p.getRejectedAt()==null?p.getProposal():JSON.nullNode()));
    }

    // Display only. Never grant eligibility or change a stored plan or its review.
    public Map<Long,String> displayEquipment(List<Exercises> catalogue, List<ExerciseCatalogMetadata> rows) {
        var proposalsById=latest();
        var byId=rows.stream().collect(Collectors.toMap(ExerciseCatalogMetadata::getExerciseId,r->r));
        var result=new HashMap<Long,String>();
        for(var exercise:catalogue){
            var id=exercise.getId();
            var candidate=resolve(exercise,byId.get(id),proposalsById.get(id));
            if(candidate==null || candidate.metadata().equipment().isEmpty())continue;
            result.put(id,candidate.metadata().equipment().stream().map(Enum::name).sorted().collect(Collectors.joining(", ")));
        }
        return result;
    }

    static boolean permits(Context c, ProtocolRegistry.Rule rule) {
        return c.readiness().screening()==OptPhasePolicy.Screening.CLEARED
                && c.readiness().capacity()==Capacity.INDEPENDENT && c.declaredConditions().isEmpty()
                && c.recovery()==Recovery.NORMAL && c.experience()!=Level.LOW
                && c.readiness().observedPreparation().contains(ProtocolRegistry.Preparation.STABILITY_UNDER_LOAD)
                && rule.phase()!=OptPhase.POWER && rule.phase()!=OptPhase.MAXIMAL_STRENGTH;
    }

    Candidate current(ExerciseCatalogMetadata row,long version) {
        if(row==null || !inferred(version)) return null;
        var exercise=exercises.findById(row.getExerciseId()).orElse(null);
        if(exercise==null || exercise.isArchived()) return null;
        var p=proposals.findFirstByExerciseIdOrderByIdDesc(row.getExerciseId()).orElse(null);
        var c=resolve(exercise,row,p==null?null:p.getRejectedAt()!=null?JSON.nullNode():p.getProposal());
        return c!=null && c.revision()==version ? c : null;
    }

    Candidate resolve(Exercises e,ExerciseCatalogMetadata row,JsonNode proposal) {
        if(row==null || e.isArchived() || !Objects.equals(row.getExerciseId(),e.getId())) return null;
        proposal=evidence(e,proposal);
        var m=row.getMetadata();
        String evidence;
        if(row.getState()==ExerciseCatalogMetadata.State.PROPOSED && m!=null) {
            if(!validator.validate(m).isEmpty() || m.functionalCapacity().isEmpty() || m.contractions().isEmpty()
                    || m.planes().isEmpty() || m.references().isEmpty() || m.restrictions()==null
                    || m.impact()==Level.HIGH || m.stabilityDemand()==Level.HIGH || m.motorControlDemand()==Level.HIGH
                    || ExerciseMetadataService.legacyCategoryConflicts(e.getCategory(),m.patterns())) return null;
            evidence="submitted:"+row.getRevision();
        } else if(row.getState()==ExerciseCatalogMetadata.State.PENDING_REVIEW && m==null && proposal!=null) {
            m=structured(e,proposal);
            if(m==null && proposal.path("metadata").path("functionalCapacity").isEmpty()) m=infer(e,proposal.path("metadata"));
            if(m==null || ExerciseMetadataService.legacyCategoryConflicts(e.getCategory(),m.patterns())) return null;
            evidence=proposal.path("metadata").toString();
        } else return null;
        // Stable, JS-safe namespace distinct from signed catalogue revisions. Video edits are independent.
        String identity=Arrays.asList("technical-v1",e.getId(),e.getName(),e.getCategory(),e.getSubcategory(),
                e.getClinicalIndications(),row.getRevision(),evidence).toString();
        try {
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            long key=TECH | (java.nio.ByteBuffer.wrap(digest).getLong() & (TECH-1));
            return new Candidate(e.getId(),key,e.getName(),m);
        } catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON=new com.fasterxml.jackson.databind.ObjectMapper();

    private ExerciseMetadata structured(Exercises exercise,JsonNode proposal) {
        if(!proposal.path("uncertainFields").isArray() || !proposal.path("uncertainFields").isEmpty()
                || !proposal.path("qualityFindings").isEmpty()) return null;
        try {
            var data=JSON.treeToValue(proposal.get("metadata"),ExerciseMetadata.class);
            if(data==null || !validator.validate(data).isEmpty() || data.references().isEmpty()
                    || data.planes().isEmpty() || data.contractions().isEmpty()
                    || data.impact()==Level.HIGH || data.stabilityDemand()==Level.HIGH || data.motorControlDemand()==Level.HIGH
                    || ExerciseMetadataService.legacyCategoryConflicts(exercise.getCategory(),data.patterns())) return null;
            return data;
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex) { return null; }
    }

    private static boolean contains(JsonNode m,String field,String value) {
        for(var x:m.path(field)) if(value.equals(x.asText())) return true;
        return false;
    }

    private static boolean matches(JsonNode m,String field,Enum<?> value) {
        var node=m.path(field);
        return node.isMissingNode() || node.isArray() && node.size()==1 && node.get(0).asText().equals(value.name());
    }

    // Only low-complexity accessory patterns with concordant inventory and proposal.
    // Unknown precautions never qualify as clinical clearance. Use only in screened drafts.
    static ExerciseMetadata infer(Exercises e,JsonNode m) {
        var tags=new HashSet<>(Arrays.asList(Objects.toString(e.getClinicalIndications(),"").split(",")));
        if(!(tags.contains("HIPERTROFIA") || tags.contains("ISOLAMENTO")) || !m.isObject() || !m.has("primaryMuscles") || !m.has("equipment")
                || m.path("restrictions").size()!=0 || m.path("alternativeEquipment").size()!=0
                || m.path("eligibilityExtensions").size()!=0
                || !m.path("laterality").asText("BILATERAL").equals("BILATERAL")
                || !m.path("impact").asText("LOW").equals("LOW")
                || !Collections.disjoint(tags,Set.of("UNILATERAL","UNIPODAL","BALISTICO","REABILITACAO","DOR","INSTAVEL"))) return null;
        String name=java.text.Normalizer.normalize(e.getName().toLowerCase(Locale.ROOT),java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replaceAll("[^a-z0-9]+"," ").strip();
        Pattern pattern=Pattern.ISOLATION;
        Plane plane=Plane.SAGITTAL;
        Muscle muscle;
        Equipment gear;
        Set<Muscle> secondary=Set.of();
        if(tags.contains("GRANDE_DORSAL") && matches(m,"patterns",Pattern.VERTICAL_PULL) && m.has("patterns")
                && ((tags.contains("MAQUINA") && tags.contains("PEGADA_ABERTA") && name.contains("maquina"))
                || (tags.contains("POLIA") && tags.contains("PUXAR_VERTICAL") && tags.contains("PEGA_NEUTRA") && name.contains("polia")))
                && name.startsWith("puxada ")){
            muscle=Muscle.LATISSIMUS_DORSI; gear=tags.contains("MAQUINA")?Equipment.MACHINE:Equipment.CABLE;
            pattern=Pattern.VERTICAL_PULL; plane=Plane.FRONTAL;
            secondary=Set.of(Muscle.BICEPS,Muscle.FOREARMS,Muscle.TRAPEZIUS);
        } else if(tags.contains("BICEPS") && tags.contains("PEGADA_NEUTRA") && tags.contains("BRAQUIORRADIAL")
                && (name.contains("martelo") || name.contains("hammer")) && m.has("patterns")){
            muscle=Muscle.BICEPS; gear=tags.contains("HALTERES")?Equipment.DUMBBELL:Equipment.CABLE;
            secondary=Set.of(Muscle.FOREARMS);
        } else if(tags.contains("PEITORAL_MEDIO") && tags.contains("ADUCAO_HORIZONTAL") && (name.equals("peck deck") || name.equals("crossover on the middle pulley"))){
            muscle=Muscle.PECTORALS; gear=tags.contains("POLIA")?Equipment.CABLE:Equipment.MACHINE; plane=Plane.TRANSVERSE;
            secondary=Set.of(Muscle.DELTOIDS);
        } else if(tags.contains("DELTOIDE_POSTERIOR") && tags.contains("ABDUCAO_HORIZONTAL") && name.equals("inverted crucifix on the machine")){
            muscle=Muscle.DELTOIDS; gear=Equipment.MACHINE; plane=Plane.TRANSVERSE;
            secondary=Set.of(Muscle.TRAPEZIUS,Muscle.RHOMBOIDS);
        } else if(tags.contains("QUADRICEPS") && tags.contains("EXTENSAO_JOELHO") && name.equals("cadeira extensora")){
            muscle=Muscle.QUADRICEPS; gear=Equipment.MACHINE;
        } else if(tags.contains("ISQUIOTIBIAIS") && tags.contains("FLEXAO_JOELHO") && name.equals("cadeira flexora")){
            muscle=Muscle.HAMSTRINGS; gear=Equipment.MACHINE;
            secondary=Set.of(Muscle.CALVES);
        } else if(tags.contains("MAQUINA") && m.has("patterns") && tags.stream().anyMatch(x->x.startsWith("PEITORAL_"))
                && name.matches("(chest press machine|supino (inclinado|declinado) (na )?maquina( convergente)?)")){
            muscle=Muscle.PECTORALS; gear=Equipment.MACHINE; plane=Plane.TRANSVERSE;
            pattern=Pattern.HORIZONTAL_PUSH; secondary=Set.of(Muscle.DELTOIDS,Muscle.TRICEPS);
        } else if(tags.contains("BICEPS") && tags.contains("FLEXAO_COTOVELO") && name.matches("curl bicep(s)? (com halteres|na maquina)")){
            muscle=Muscle.BICEPS; gear=name.endsWith("maquina")?Equipment.MACHINE:Equipment.DUMBBELL;
            secondary=Set.of(Muscle.FOREARMS);
        } else if(tags.contains("TRICEPS") && tags.contains("EXTENSAO_COTOVELO") && tags.contains("POLIA_ALTA")
                && name.matches("triceps na polia com (corda|barra)")){
            muscle=Muscle.TRICEPS; gear=Equipment.CABLE;
        } else if(tags.contains("GEMEOS") && name.matches("gemeos (sentado )?na maquina")){
            muscle=Muscle.CALVES; gear=Equipment.MACHINE;
        } else if(tags.contains("DELTOIDE_LATERAL") && tags.contains("ABDUCAO_OMBRO")
                && name.matches("elevacao lateral( com halteres em pe| na maquina convergente)?")){
            muscle=Muscle.DELTOIDS; gear=name.contains("maquina")?Equipment.MACHINE:Equipment.DUMBBELL;
            secondary=Set.of(Muscle.TRAPEZIUS,Muscle.ROTATOR_CUFF);
        } else return null;
        Articulation joints=pattern==Pattern.ISOLATION?Articulation.SINGLE_JOINT:Articulation.MULTI_JOINT;
        if(!matches(m,"patterns",pattern) || !m.path("articulation").asText(joints.name()).equals(joints.name())
                || !matches(m,"primaryMuscles",muscle) || !matches(m,"equipment",gear)
                || !(gear==Equipment.CABLE ? tags.contains("POLIA_ALTA") || tags.contains("POLIA") || tags.contains("POLIA_BAIXA") : tags.contains(gear==Equipment.MACHINE?"MAQUINA":"HALTERES"))) return null;
        for(String field:List.of("difficulty","stabilityDemand","motorControlDemand"))
            if("HIGH".equals(m.path(field).asText())) return null;
        if(m.has("functionalCapacity") && !m.path("functionalCapacity").isEmpty() && !contains(m,"functionalCapacity","INDEPENDENT")) return null;
        if(m.has("goals") && !contains(m,"goals","HYPERTROPHY")) return null;
        if(m.has("optPhases") && !contains(m,"optPhases","MUSCULAR_DEVELOPMENT")) return null;
        var levels=EnumSet.of(Level.HIGH,Level.MODERATE);
        if(m.has("experience")) levels.removeIf(l -> !contains(m,"experience",l.name()));
        if(levels.isEmpty()) return null;
        return new ExerciseMetadata(Set.of(muscle),secondary,Set.of(pattern),
                Set.of(tags.contains("DELTOIDE_LATERAL")?Plane.FRONTAL:plane),Set.of(gear),Set.of(),
                Level.MODERATE,Level.MODERATE,Level.MODERATE,Level.LOW,Laterality.BILATERAL,
                Set.of(Contraction.CONCENTRIC,Contraction.ECCENTRIC),joints,
                Set.of(OptPhase.MUSCULAR_DEVELOPMENT),Set.of(Goal.HYPERTROPHY),levels,Set.of(Capacity.INDEPENDENT),
                Set.of(),Set.of("INFERRED_FROM_CATALOGUE_TAGS_AND_PROPOSAL"));
    }
}

