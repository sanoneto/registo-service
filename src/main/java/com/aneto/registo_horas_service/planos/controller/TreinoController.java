package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.ComplexTrainingSaveDTO;
import com.aneto.registo_horas_service.planos.dto.TreinoDTO;
import com.aneto.registo_horas_service.planos.mapper.TreinoMapper;
import com.aneto.registo_horas_service.planos.modelos.Treino;
import com.aneto.registo_horas_service.planos.service.Impl.TreinoServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import com.aneto.registo_horas_service.planos.service.LegacyTrainingAccess;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.HashSet;
import static com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation.READ_RECORDS;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/registros-treino")
@RequiredArgsConstructor

public class TreinoController {

    private final TreinoServiceImpl service;
    private final TreinoMapper mapper;
    private final LegacyTrainingAccess access;
    private final TreinoRepository records;

    @PostMapping("/save-complex")
    public ResponseEntity<String> saveComplex(@RequestBody ComplexTrainingSaveDTO dto, Authentication actor,
                                               @RequestHeader(value = "Idempotency-Key", required = false) java.util.UUID key) {
        service.salvarTudoComCalculo(dto, actor, key);
        return ResponseEntity.ok("Dados guardados com sucesso e saldo atualizado.");
    }

    @PostMapping("/plano/{planoId}/enviar-comprovativo")
    public ResponseEntity<String> enviarComprovativoAssinaturas(@PathVariable("planoId") Long planoId, Authentication actor) {
        service.reenviarComprovativoAssinaturas(planoId, actor);
        return ResponseEntity.ok("Comprovativo de assinaturas enviado por e-mail com sucesso.");
    }

    @PostMapping("/salvar-lista")
    public ResponseEntity<Page<TreinoDTO>> salvarLista(
            @RequestBody List<Treino> registros,
            @PageableDefault(sort = "id", direction = Sort.Direction.ASC, size = 10) Pageable paginacao, Authentication actor) {
        List<Treino> salvos = service.salvarLista(registros, actor);

        List<TreinoDTO> dtos = salvos.stream()
                .map(mapper::toTreinoDTO)
                .collect(Collectors.toList());

        int start = (int) paginacao.getOffset();
        int end = Math.min((start + paginacao.getPageSize()), dtos.size());

        if (start > dtos.size()) {
            return ResponseEntity.ok(new PageImpl<>(List.of(), paginacao, dtos.size()));
        }

        Page<TreinoDTO> pagina = new PageImpl<>(
                dtos.subList(start, end),
                paginacao,
                dtos.size()
        );

        return ResponseEntity.ok(pagina);
    }

    @GetMapping("/todos")
    public ResponseEntity<Page<TreinoDTO>> listarTodos(
            @RequestParam(required = false, defaultValue = "") String termo,
            @PageableDefault(sort = "data", direction = Sort.Direction.DESC, size = 100) Pageable paginacao, Authentication actor) {

        var scope = access.resolve(actor);
        var members = new HashSet<>(access.delegatedMembers(scope, READ_RECORDS));
        if (scope.memberNumber() != null && !scope.memberNumber().isBlank()) members.add(scope.memberNumber());
        Page<Treino> found = scope.administrator() ? service.listarTodosPaginado(termo, paginacao)
                : members.isEmpty() ? Page.empty(paginacao) : records.findOwned(members, termo, paginacao);
        return ResponseEntity.ok(found.map(mapper::toTreinoDTO));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarRegisto(@PathVariable("id") Long id, Authentication actor) {
        access.requireAdministrator(actor);
        if (service.eliminarRegisto(id)) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }
}
