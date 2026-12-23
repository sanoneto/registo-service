package com.aneto.registo_horas_service.registoHoras.service;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import com.aneto.registo_horas_service.registoHoras.repository.OrcamentoMensalRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrcamentoMensalService {

    private static final Pattern MES_REFERENCIA_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private static final ObjectMapper JSON = new ObjectMapper();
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

        // Serializa escritas do mesmo titular, incluindo meses ainda inexistentes.
        repository.bloquearEscritasDoTitular(safeUser.toString());
        OrcamentoMensalEntity entity = repository
                .findByUserPublicIdAndMesReferencia(safeUser, safeMes)
                .orElseGet(() -> {
                    OrcamentoMensalEntity novo = new OrcamentoMensalEntity();
                    novo.setUserPublicId(safeUser);
                    novo.setMesReferencia(safeMes);
                    return novo;
                });

        if (safePayload.containsKey("requestId") && !(safePayload.get("requestId") instanceof String)
                || safePayload.containsKey("userKey") && !safeUser.toString().equals(safePayload.get("userKey"))
                || safePayload.containsKey("monthKey") && !safeMes.equals(safePayload.get("monthKey")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String requestId = safePayload.get("requestId") instanceof String id ? id : null;
        if(requestId != null && (!requestId.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") ||
            !safePayload.containsKey("expectedRevision"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if(requestId!=null && requestId.equals(revisao(entity))) {
            if (!Objects.equals(entity.getSnapshotJson().get("requestHash"), requestHash(safePayload)))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            return toSnapshotPayload(entity);
        }
        if (safePayload.containsKey("expectedRevision") && !Objects.equals(safePayload.get("expectedRevision"), revisao(entity)))
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "O orçamento foi alterado noutra sessão.");
        if(requestId!=null && !Objects.equals(safePayload.get("expectedServerTime"),
                entity.getUpdatedAt()==null ? null : entity.getUpdatedAt().toString()))
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);

        if (!safePayload.containsKey("expectedRevision") && safePayload.containsKey("serverUpdatedAt") &&
                entity.getUpdatedAt()!=null && !entity.getUpdatedAt().toString().equals(safePayload.get("serverUpdatedAt")))
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
        if (!safePayload.containsKey("expectedRevision") && entity.getId()!=null && entity.getClientUpdatedAt()!=null
                && !entity.getClientUpdatedAt().isBefore(incomingClientUpdatedAt)) return toSnapshotPayload(entity);

        Map<String,Object> normalizedSnapshot;
        if(safePayload.get("restoreFrom") instanceof String version) {
            if(requestId==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            String raw=repository.previous(safeUser,safeMes,UUID.fromString(version))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            try {
                normalizedSnapshot=JSON.readValue(raw,new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){});
            } catch(JsonProcessingException ex) { throw new ResponseStatusException(HttpStatus.CONFLICT); }
            if (!safeUser.toString().equals(normalizedSnapshot.get("userKey")) ||
                !safeMes.equals(normalizedSnapshot.getOrDefault("monthKey",normalizedSnapshot.get("mesReferencia"))) ||
                !safeMes.equals(normalizedSnapshot.getOrDefault("mesReferencia",safeMes)) ||
                !Objects.equals(1,normalizedSnapshot.get("schemaVersion")) ||
                !(normalizedSnapshot.get("incomes") instanceof List && normalizedSnapshot.get("savings") instanceof List &&
                  normalizedSnapshot.get("fixedExpenses") instanceof List && normalizedSnapshot.get("variableExpenses") instanceof List &&
                  normalizedSnapshot.get("mealAllowance") instanceof Map ||
                  normalizedSnapshot.get("receitas") instanceof List && normalizedSnapshot.get("despesas") instanceof List))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            incomingClientUpdatedAt=Instant.now();
            schemaVersion=1;
            normalizedSnapshot.put("updatedAt",incomingClientUpdatedAt.toString());
        } else {
            if(requestId!=null && (!(safePayload.get("incomes") instanceof List) ||
               !(safePayload.get("fixedExpenses") instanceof List) || !(safePayload.get("variableExpenses") instanceof List) ||
               !(safePayload.get("savings") instanceof List) || !(safePayload.get("mealAllowance") instanceof Map) ||
               !safeMes.equals(safePayload.get("monthKey")) || schemaVersion!=1))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            normalizedSnapshot = buildNormalizedSnapshot(safeUser,safeMes,schemaVersion,incomingClientUpdatedAt,safePayload);
        }
        validarFaturasDuplicadas(safeUser, safeMes, entity.getSnapshotJson(), normalizedSnapshot);
        normalizedSnapshot.put("revision", requestId==null ? UUID.randomUUID().toString() : requestId);
        if(requestId!=null) normalizedSnapshot.put("requestHash",requestHash(safePayload));
        entity.setSchemaVersion(schemaVersion);
        entity.setClientUpdatedAt(incomingClientUpdatedAt);
        entity.setSnapshotJson(normalizedSnapshot);

        OrcamentoMensalEntity saved = repository.saveAndFlush(entity);
        return toSnapshotPayload(saved);
    }
    private Object revisao(OrcamentoMensalEntity entidade) {
        return entidade.getSnapshotJson() == null ? null : entidade.getSnapshotJson().get("revision");
    }

    private void validarFaturasDuplicadas(UUID titular, String mes, Map<String, Object> anterior, Map<String, Object> atual) {
        Map<String, Set<String>> anteriores = identificarFaturas(anterior);
        Map<String, Set<String>> novas = identificarFaturas(atual);
        novas.forEach((chave, ids) -> {
            if (ids.size() > 1 && !anteriores.getOrDefault(chave, Set.of()).containsAll(ids)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Fatura duplicada no orçamento do mês.");
            }
        });

        Set<String> identidadesNovas = new HashSet<>();
        novas.forEach((chave, ids) -> {
            if (!anteriores.getOrDefault(chave, Set.of()).containsAll(ids)) identidadesNovas.add(chave);
        });
        if (identidadesNovas.isEmpty()) return;
        for (OrcamentoMensalEntity outro : repository.findAllByUserPublicIdOrderByMesReferenciaDesc(titular)) {
            if (mes.equals(outro.getMesReferencia())) continue;
            if (!Collections.disjoint(identidadesNovas, identificarFaturas(outro.getSnapshotJson()).keySet())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Fatura já registada noutro mês.");
            }
        }
    }

    private Map<String, Set<String>> identificarFaturas(Map<String, Object> snapshot) {
        Map<String, Set<String>> faturas = new HashMap<>();
        if (snapshot == null) return faturas;
        int posicao = 0;
        for (String lista : List.of("fixedExpenses", "variableExpenses")) {
            if (!(snapshot.get(lista) instanceof List<?> itens)) continue;
            for (Object valor : itens) {
                if (!(valor instanceof Map<?, ?> item)) continue;
                posicao++;
                // Inclui a posição quando faltam IDs e deteta uma cópia com o mesmo ID.
                String id = item.get("id") instanceof String texto && !texto.isBlank() ? texto : "#" + posicao;
                Set<String> chaves = new HashSet<>();
                if (item.get("invoiceKeys") instanceof List<?> keys) {
                    keys.forEach(key -> {
                        if (!(key instanceof String texto)) return;
                        try {
                            var valores = JSON.readTree(texto);
                            if (valores != null && valores.isArray() && valores.size() == 3
                                    && valores.get(0).isTextual() && valores.get(1).isTextual() && valores.get(2).isTextual()) {
                                adicionarIdentidade(chaves, valores.get(0).asText(), valores.get(1).asText(), valores.get(2).asText());
                            }
                        } catch (JsonProcessingException ignorada) {
                            // Um identificador legado inválido não anula as restantes identidades.
                        }
                    });
                }
                if (item.get("nifEmitente") instanceof String nif) {
                    adicionarIdentidade(chaves, nif, "G", item.get("numeroDocumento"));
                    adicionarIdentidade(chaves, nif, "H", item.get("atcud"));
                }
                if (item.get("qrRaw") instanceof String qr) {
                    Map<String, String> campos = new HashMap<>();
                    for (String parte : qr.split("\\*")) {
                        int separador = parte.indexOf(':');
                        if (separador > 0) campos.putIfAbsent(parte.substring(0, separador).strip().toUpperCase(Locale.ROOT),
                                parte.substring(separador + 1).strip());
                    }
                    adicionarIdentidade(chaves, campos.get("A"), "G", campos.get("G"));
                    adicionarIdentidade(chaves, campos.get("A"), "H", campos.get("H"));
                }
                for (String chave : chaves) {
                    Set<String> ids = faturas.computeIfAbsent(chave, ignored -> new HashSet<>());
                    if (!ids.add(id)) ids.add(id + "#" + posicao);
                }
            }
        }
        return faturas;
    }

    private void adicionarIdentidade(Set<String> chaves, String nif, String tipo, Object valor) {
        if (nif == null || !nif.matches("\\d{9}") || !(valor instanceof String texto)) return;
        String normalizado = texto.strip().toUpperCase(Locale.ROOT);
        if (normalizado.isEmpty() || normalizado.length() > 100) return;
        if ("G".equals(tipo) || ("H".equals(tipo) && normalizado.matches("[A-Z0-9]+-[0-9]+"))) {
            chaves.add(nif + ":" + tipo + ":" + normalizado);
        }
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
        result.remove("requestHash");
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

    @Transactional(readOnly = true)
    public List<Object> history(String user, String month, int start) {
        if (start < 0 || start > 1000000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return decode(repository.history(normalizeUser(user),normalizeMesReferencia(month),start));
    }

    private static List<Object> decode(List<String> rows) {
        return rows.stream().map(row -> {
            try { return JSON.readValue(row, Object.class); }
            catch (JsonProcessingException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR); }
        }).toList();
    }

    public record Rule(String nif, String category, UUID revision, String name, Boolean active, String source) {}
    private static final Set<String> CATEGORIES = Set.of("groceries","electricity","energy","telecom","dining",
        "transport","health","shopping","rent","water","gym","subscriptions","fuel","leisure","clothing",
        "home","miscellaneous","other");

    private void validate(Rule rule, boolean admin) {
        String nif = rule.nif();
        if (nif == null || !nif.matches(admin ? "5[0-9]{8}" : "[1-9][0-9]{8}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        int sum=0;
        for(int i=0;i<8;i++) sum += (nif.charAt(i)-'0')*(9-i);
        if ((11-sum%11)%11%10 != nif.charAt(8)-'0' ||
            (rule.category()==null ? admin : !CATEGORIES.contains(rule.category())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    @Transactional(readOnly = true)
    public List<Object> preferences(String user) {
        return decode(repository.preferences(normalizeUser(user)));
    }

    @Transactional
    public List<Object> prefer(String user, List<Rule> rules) {
        UUID owner=normalizeUser(user);
        if (rules.size()>500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        repository.bloquearEscritasDoTitular(owner.toString());
        for (Rule rule:rules) {
            if(rule==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            validate(rule,false);
            if(repository.prefer(owner,rule.nif(),rule.category(),rule.revision())==0 &&
                preferences(user).stream().noneMatch(r -> r instanceof Map<?,?> m &&
                    rule.nif().equals(m.get("nif")) && Objects.equals(rule.category(),m.get("category"))))
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
        }
        return preferences(user);
    }

    @Transactional(readOnly = true)
    public List<Object> catalogue(boolean admin) { return decode(repository.catalogue(admin)); }

    @Transactional
    public void publish(String user, Rule rule) {
        validate(rule,true);
        if (rule.name()==null || rule.name().isBlank() || rule.name().length()>180 || rule.active()==null ||
            rule.source()==null || !rule.source().matches("https://[^\\s]+.{0,1000}") || rule.source().length()>1024)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if(repository.publish(normalizeUser(user),rule.nif(),rule.name().strip(),rule.category(),rule.active(),
                rule.source(),rule.revision())!=1) throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
    }

    private String requestHash(Map<String,Object> payload) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(JSON.writer().with(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .writeValueAsBytes(payload)));
        } catch (java.security.NoSuchAlgorithmException | JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
