package com.aneto.registo_horas_service.registoHoras.service;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import com.aneto.registo_horas_service.registoHoras.repository.OrcamentoMensalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrcamentoMensalService {

    private static final Pattern MES_REFERENCIA_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final OrcamentoMensalRepository repository;

    public OrcamentoMensalService(OrcamentoMensalRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Optional<?> obterPorMes(String userPublicId, String mesReferencia) {
        UUID safeUser = normalizeUser(userPublicId);
        String safeMes = normalizeMesReferencia(mesReferencia);
        return repository.findByUserPublicIdAndMesReferencia(safeUser, safeMes)
                .map(this::toSnapshotPayload);
    }

    @Transactional(readOnly = true)
    public List<?> listarMeses(String userPublicId) {
        UUID safeUser = normalizeUser(userPublicId);
        return repository.findAllByUserPublicIdOrderByMesReferenciaDesc(safeUser)
                .stream()
                .map(this::toSnapshotPayload)
                .toList();
    }

    @Transactional
    public Map<String, Object> upsertPorMes(
            String userPublicId,
            String mesReferencia,
            Map<String, Object> payload
    ) {
        UUID safeUser = normalizeUser(userPublicId);
        String safeMes = normalizeMesReferencia(mesReferencia);
        Map<String, Object> safePayload = payload != null ? payload : Collections.emptyMap();

        int schemaVersion = extractSchemaVersion(safePayload.get("schemaVersion"));
        Instant incomingClientUpdatedAt = extractClientUpdatedAt(safePayload.get("updatedAt"));

        OrcamentoMensalEntity entity = repository
                .findByUserPublicIdAndMesReferencia(safeUser, safeMes)
                .orElseGet(() -> {
                    OrcamentoMensalEntity novo = new OrcamentoMensalEntity();
                    novo.setUserPublicId(safeUser);
                    novo.setMesReferencia(safeMes);
                    return novo;
                });

        if (entity.getId() != null
                && entity.getClientUpdatedAt() != null
                && entity.getClientUpdatedAt().isAfter(incomingClientUpdatedAt)) {
            return toSnapshotPayload(entity);
        }

        Map<String, Object> normalizedSnapshot = buildNormalizedSnapshot(
                safeUser,
                safeMes,
                schemaVersion,
                incomingClientUpdatedAt,
                safePayload
        );

        entity.setSchemaVersion(schemaVersion);
        entity.setClientUpdatedAt(incomingClientUpdatedAt);
        entity.setSnapshotJson(normalizedSnapshot);

        OrcamentoMensalEntity saved = repository.save(entity);
        return toSnapshotPayload(saved);
    }
    private Map<String, Object> buildNormalizedSnapshot(
            UUID userPublicId,
            String mesReferencia,
            int schemaVersion,
            Instant clientUpdatedAt,
            Map<String, Object> source
    ) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("schemaVersion", schemaVersion);
        snapshot.put("userKey", userPublicId.toString());
        snapshot.put("mesReferencia", mesReferencia);
        snapshot.put("monthKey", mesReferencia);

        snapshot.put("currency", source.getOrDefault("currency", "EUR"));
        snapshot.put("eurToGbpRate", source.getOrDefault("eurToGbpRate", 0.85));

        snapshot.put("incomes", source.get("incomes") instanceof List<?> list ? list : Collections.emptyList());
        snapshot.put("mealAllowance", source.get("mealAllowance") instanceof Map<?, ?> map ? map : Collections.emptyMap());
        snapshot.put("savings", source.get("savings") instanceof List<?> list ? list : Collections.emptyList());
        snapshot.put("fixedExpenses", source.get("fixedExpenses") instanceof List<?> list ? list : Collections.emptyList());
        snapshot.put("variableExpenses", source.get("variableExpenses") instanceof List<?> list ? list : Collections.emptyList());

        if (source.containsKey("receitas")) {
            snapshot.put("receitas", source.get("receitas"));
        }
        if (source.containsKey("despesas")) {
            snapshot.put("despesas", source.get("despesas"));
        }
        if (source.containsKey("metaPoupanca")) {
            snapshot.put("metaPoupanca", source.get("metaPoupanca"));
        }

        if (source.get("uiState") instanceof Map<?, ?> uiStateMap) {
            Map<String, Object> safeUiState = new LinkedHashMap<>();
            uiStateMap.forEach((k, v) -> {
                if (k != null) {
                    safeUiState.put(String.valueOf(k), v);
                }
            });
            snapshot.put("uiState", safeUiState);
        }

        snapshot.put("updatedAt", clientUpdatedAt.toString());
        snapshot.put("syncStatus", "synced");
        return snapshot;
    }


    private Map<String, Object> toSnapshotPayload(OrcamentoMensalEntity entity) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (entity.getSnapshotJson() != null) {
            result.putAll(entity.getSnapshotJson());
        }
        result.put("schemaVersion", entity.getSchemaVersion());
        result.put("userKey", entity.getUserPublicId() != null ? entity.getUserPublicId().toString() : null);
        result.put("mesReferencia", entity.getMesReferencia());
        if (entity.getClientUpdatedAt() != null) {
            result.put("updatedAt", entity.getClientUpdatedAt().toString());
        }
        if (entity.getUpdatedAt() != null) {
            result.put("serverUpdatedAt", entity.getUpdatedAt().toString());
        }
        result.put("syncStatus", "synced");
        return result;
    }

    private int extractSchemaVersion(Object rawVersion) {
        if (rawVersion instanceof Number num) {
            return Math.max(1, num.intValue());
        }
        return 1;
    }

    private Instant extractClientUpdatedAt(Object rawUpdatedAt) {
        if (rawUpdatedAt instanceof String str && !str.isBlank()) {
            try {
                return Instant.parse(str);
            } catch (Exception ignored) {
                return Instant.now();
            }
        }
        return Instant.now();
    }

    private String normalizeMesReferencia(String mesReferencia) {
        if (mesReferencia == null || mesReferencia.isBlank()) {
            throw new IllegalArgumentException("Mês de referência inválido.");
        }
        String trimmed = mesReferencia.trim();
        if (!MES_REFERENCIA_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Formato de mês de referência inválido (esperado YYYY-MM): " + mesReferencia);
        }
        return trimmed;
    }

    private UUID normalizeUser(String userPublicId) {
        if (userPublicId == null || userPublicId.isBlank()) {
            throw new IllegalArgumentException("Identificador de utilizador inválido.");
        }
        try {
            return UUID.fromString(userPublicId.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Identificador de utilizador UUID inválido: " + userPublicId, ex);
        }
    }
}