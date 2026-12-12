package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.modelos.PrecoPT;
import com.aneto.registo_horas_service.planos.service.IPrecoPTService;
import com.aneto.registo_horas_service.planos.service.LegacyTrainingAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;



@RestController
@RequestMapping("/api/precos-pt")
@RequiredArgsConstructor
public class PrecoPTController {

    // O Spring injeta automaticamente a classe que implementa IPrecoPTService
    private final IPrecoPTService service;
    private final LegacyTrainingAccess access;

    @GetMapping
    public List<PrecoPT> listar() {
        return service.listarTodos();
    }

    @GetMapping("/{id}")
    public ResponseEntity<PrecoPT> buscar(@PathVariable Long id) {
        return service.buscarPorId(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<PrecoPT> criar(@RequestBody PrecoPT precoPT, Authentication actor) {
        access.requireAdministrator(actor);
        PrecoPT novoPreco = service.salvar(precoPT);
        return new ResponseEntity<>(novoPreco, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<PrecoPT> atualizar(@PathVariable Long id, @RequestBody PrecoPT precoPT, Authentication actor) {
        access.requireAdministrator(actor);
        PrecoPT atualizado = service.atualizar(id, precoPT);
        return atualizado != null ? ResponseEntity.ok(atualizado) : ResponseEntity.notFound().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletar(@PathVariable Long id, Authentication actor) {
        access.requireAdministrator(actor);
        service.deletar(id);
        return ResponseEntity.noContent().build();
    }
    @PostMapping("/lista")
    public ResponseEntity<List<PrecoPT>> criarLista(@RequestBody List<PrecoPT> listaPrecos, Authentication actor) {
        access.requireAdministrator(actor);
        List<PrecoPT> novosPrecos = new ArrayList<>();
        for (PrecoPT preco : listaPrecos) {
            novosPrecos.add(service.salvar(preco));
        }
        return new ResponseEntity<>(novosPrecos, HttpStatus.CREATED);
    }
}
