package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PlanLifecycleService {
    private final TrainingExecutionAuthorization auth;
    private final PlanoRepository plans;

    public record Decision(String next, String reason, String review, boolean manage,
                           boolean associate, boolean activate, boolean execute, boolean reopen) {}

    static LocalDate today() {
        return LocalDate.now(java.time.ZoneId.of("Europe/Lisbon"));
    }

    static boolean expired(PlanoResponseDTO p, LocalDate today) {
        return p.getDataFim() != null && LocalDate.parse(p.getDataFim()).isBefore(today);
    }

    static boolean executable(PlanoResponseDTO p, LocalDate today) {
        return p.isContaAssociada() && "ATIVO".equals(p.getEstadoPlano())
                && "FINALIZADO".equals(p.getEstadoPedido()) && !expired(p,today)
                && (p.getDataInicio()==null || !LocalDate.parse(p.getDataInicio()).isAfter(today));
    }

    @Transactional(readOnly=true)
    public void describe(java.util.List<PlanoResponseDTO> page, Authentication actor) {
        var links=page.stream().map(PlanoResponseDTO::getLink).filter(java.util.Objects::nonNull).distinct().toList();
        var snapshots=auth.snapshots(links);
        var today=today();
        for (var p:page) {
            p.setLifecycle(decide(p,actor,today,()->auth.publicationReview(p,snapshots.get(p.getLink()))));
        }
    }

    Decision decide(PlanoResponseDTO p, Authentication actor, LocalDate today) {
        return decide(p,actor,today,()->auth.publicationReview(p));
    }

    private Decision decide(PlanoResponseDTO p, Authentication actor, LocalDate today,
                            java.util.function.BooleanSupplier check) {
        boolean assigned = auth.isAssignedSpecialist(p,actor);
        boolean manage = assigned;
        boolean closed = "FECHADO".equals(p.getEstadoPedido());
        boolean pending = "PENDENTE".equals(p.getEstadoPedido());
        boolean linked = p.isContaAssociada();
        boolean associate = assigned && p.getClienteId()==null && !closed && (pending || "FINALIZADO".equals(p.getEstadoPedido()));
        boolean access = p.getAcesso()==null || "ACTIVE".equals(p.getAcesso());
        boolean future = p.getDataInicio()!=null && LocalDate.parse(p.getDataInicio()).isAfter(today);
        boolean run = p.isDisponivel() && executable(p,today) && access;
        boolean unassigned=!assigned && (p.getEspecialista()==null || p.getEspecialista().isBlank()
                || "Sem Especialista".equals(p.getEspecialista()));
        String next, reason="", review="Por confirmar";
        boolean activate=false, reopen=false;
        if ("ERRO".equals(p.getEstadoPedido())) {
            next=manage?"Completar avaliação":"Aguardar correção"; reason="A geração não foi concluída.";
        } else if ("A PROCESSAR".equals(p.getEstadoPedido())) {
            next="Aguardar geração"; reason="O plano ainda está em preparação.";
        } else if (pending && unassigned) {
            next="A aguardar especialista"; reason="O pedido ainda não tem responsável.";
        } else if (!linked) {
            next=manage?"Associar cliente":"Aguardar associação"; reason=manage?"Confirme a avaliação do praticante. A associação mantém o plano pendente.":"Aguarde a associação pelo responsável.";
        } else if (expired(p,today)) {
            next="Renovar plano"; reason="O prazo do treino terminou.";
        } else if (!access || closed && p.getAcesso()==null) {
            next="Regularizar acesso"; reason="É necessário acesso comercial confirmado.";
        } else if (future) {
            next="Aguardar início"; reason="O treino começa em " + p.getDataInicio() + ".";
        } else if ("FINALIZADO".equals(p.getEstadoPedido()) && p.getAprovadoEm()==null) {
            next=assigned?"Aprovar plano":"Aguardar aprovação";
            reason="A aguardar aprovação do especialista";
            if (assigned) {
                try {
                    review=check.getAsBoolean()?"Revisto":"Sem revisão registada";
                } catch (AccessDeniedException | ResponseStatusException denied) {
                    next="Rever plano";
                    reason="Confirme o conteúdo e a revisão profissional antes de aprovar.";
                    review="Verificação necessária";
                    run=false;
                }
            }
        } else if (!manage && !run) {
            next="Aguardar publicação"; reason="A publicação compete ao responsável.";
        } else {
            try {
                boolean reviewed=check.getAsBoolean();
                review=reviewed?"Revisto":"Sem revisão registada";
                if (closed) {
                    reopen=true; next="Reabrir plano";
                } else if (run) next="Acompanhar evolução";
                else if (pending && reviewed) {
                    activate=true; next="Ativar plano";
                    if (p.getDataFim()==null) reason="Confirme o início e a duração do treino.";
                } else {
                    next="Rever plano";
                    reason=assigned?"Valide a avaliação e a prescrição para permitir a ativação.":"É necessária a revisão do especialista responsável.";
                }
            } catch (AccessDeniedException | ResponseStatusException ex) {
                next=manage?"Rever plano":"Aguardar publicação";
                reason=manage?"Verifique a revisão, o conteúdo e o catálogo antes de publicar.":"Aguarde validação profissional.";
                review="Verificação necessária"; run=false;
            }
        }
        return new Decision(next,reason,review,manage,associate,activate,run,reopen);
    }

    @Transactional
    public void defineTrainingEnd(UUID id, LocalDate end, Authentication actor) {
        var entity=plans.findForUpdate(id).orElseThrow(auth::inaccessiblePlan);
        var p=auth.loadPlan(id,false);
        auth.requirePublisher(p,actor);
        boolean renewal = entity.getDataFim()!=null && entity.getDataFim().isBefore(today());
        if (!p.isContaAssociada() || (entity.getEstadoPedido()!=EstadoPedido.PENDENTE
                && !(renewal && entity.getEstadoPedido()==EstadoPedido.FECHADO))
                || (entity.getDataFim()!=null && !renewal) || end==null || end.isBefore(today())
                || entity.getDataInicio()!=null && end.isBefore(entity.getDataInicio()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Confirme o prazo do treino e o estado atual.");
        if (renewal) {
            if (!auth.isAssignedSpecialist(p,actor) || p.getClienteId()==null) throw auth.inaccessiblePlan();
            entity.setAprovadoEm(null);
            entity.setAprovadoPor(null);
            entity.setEstadoPedido(EstadoPedido.PENDENTE);
        }
        entity.setDataFim(end);
    }

    static LocalDate trainingEnd(LocalDate start, int weeks) {
        if (start == null || weeks < 1 || start.getYear() < 1 || start.getYear() > 9999
                || weeks > java.time.temporal.ChronoUnit.DAYS.between(start, LocalDate.of(9999,12,31)) / 7 + 1)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indique a data de início e semanas completas.");
        LocalDate end = start.plusWeeks(weeks).minusDays(1);
        if (end.getYear() > 9999) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Data de fim inválida.");
        return end;
    }

    @Transactional
    public void activateForWeeks(UUID id, LocalDate start, int weeks, Authentication actor) {
        var entity = plans.findForUpdate(id).orElseThrow(auth::inaccessiblePlan);
        var plan = auth.loadPlan(id,false);
        auth.requirePublisher(plan,actor);
        LocalDate today = today();
        LocalDate end = trainingEnd(start,weeks);
        if (entity.getDataFim()!=null || entity.getEstadoPedido()!=EstadoPedido.PENDENTE
                || (start.isBefore(today) && !start.equals(entity.getDataInicio()))
                || end.isBefore(today))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Confirme as datas existentes e a duração do treino.");
        // Check the locked version and its professional review before changing either date.
        plan.setAcesso(plans.accessState(id).orElse(null));
        if (!decide(plan,actor,today).activate())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Reveja as condições de publicação.");
        entity.setDataInicio(start);
        entity.setDataFim(end);
        entity.setEstadoPedido(EstadoPedido.FINALIZADO);
        entity.setEstadoPlano(EstadoPlano.ATIVO);
    }

    @Transactional
    public void activateWithEnd(UUID id, LocalDate end, Authentication actor) {
        defineTrainingEnd(id, end, actor);
        activate(id, actor);
    }

    @Transactional
    public void activate(UUID id, Authentication actor) {
        var entity=plans.findForUpdate(id).orElseThrow(auth::inaccessiblePlan);
        var p=auth.loadPlan(id,false);
        auth.requirePublisher(p,actor);
        p.setAcesso(plans.accessState(id).orElse(null));
        if (!decide(p,actor,today()).activate())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Reveja as condições de publicação.");
        entity.setEstadoPedido(EstadoPedido.FINALIZADO);
        entity.setEstadoPlano(EstadoPlano.ATIVO);
        if(entity.getDataInicio()==null) entity.setDataInicio(today());
    }
}
