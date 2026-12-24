package com.aneto.registo_horas_service.exception;

import com.aneto.registo_horas_service.registoHoras.dto.response.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Captura centralizada de erros para toda a aplicação.
 * Formata as mensagens de erro para que o Frontend as possa interpretar facilmente.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<java.util.Map<String, String>> handleResponseStatus(
            org.springframework.web.server.ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(java.util.Map.of("message",
                ex.getReason() == null ? "Pedido recusado." : ex.getReason()));
    }

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(UsuarioNaoEncontradoException.class)
    public ResponseEntity<Object> handleUsuarioNaoEncontrado(UsuarioNaoEncontradoException ex) {

        log.error("message -> UserNaoEncontrado: {}", ex.getClass().getSimpleName());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("error", "Usuário não encontrado");
        body.put("message", ex.getMessage());

        return new ResponseEntity<>(body, HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class, jakarta.persistence.PersistenceException.class,
            org.springframework.transaction.TransactionException.class, ClassCastException.class, SerializationException.class,
            RedisSystemException.class, RedisConnectionFailureException.class})
    public ResponseEntity<ErrorResponse> handleInternalTypeOrCacheError(RuntimeException ex) {
        log.error("Falha interna de tipo ou cache: {}", ex.getClass().getSimpleName());
        return ResponseEntity.internalServerError()
                .body(new ErrorResponse("Erro interno ao processar o pedido.", HttpStatus.INTERNAL_SERVER_ERROR.value()));
    }

    // Captura erros de lógica de negócio (ex: "Limite do Pack atingido")
    // 2. Altera o handleRuntimeException para não usar o DTO ErrorResponse por enquanto
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, String>> invalidRequest(Exception ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "Formato do pedido invalido."));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, Object>> handleRuntimeException(RuntimeException e) {
        log.error("Erro de lógica/negócio: {}", e.getClass().getSimpleName());

        Map<String, Object> body = new HashMap<>();
        body.put("message", e.getMessage());
        body.put("status", HttpStatus.BAD_REQUEST.value());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotWritableException.class)
    public ResponseEntity<Map<String, Object>> handleJsonWritableException(org.springframework.http.converter.HttpMessageNotWritableException ex) {
        log.error("ERRO FATAL DE SERIALIZAÇÃO JSON: {}", ex.getClass().getSimpleName());

        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        body.put("error", "Erro ao transformar resposta em JSON");

        return new ResponseEntity<>(body, HttpStatus.INTERNAL_SERVER_ERROR);
    }
    // Captura erros de argumentos inválidos enviados pelo cliente
    @ExceptionHandler(com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException.class)
    public ResponseEntity<Map<String, String>> handleClinicalReviewRequired(
            com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException e) {
        return ResponseEntity.unprocessableEntity().body(Map.of(
                "code", "CLINICAL_REVIEW_REQUIRED",
                "message", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgumentException(IllegalArgumentException e) {
        log.error("Argumento inválido: {}", e.getClass().getSimpleName());
        ErrorResponse error = new ErrorResponse(
                e.getMessage(),
                HttpStatus.BAD_REQUEST.value()
        );
        return ResponseEntity.badRequest().body(error);
    }

    // Captura erros de validação (ex: campos @NotNull ou @NotBlank falhando)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });
        log.error("Erro de validação nos campos: {}", errors);
        return ResponseEntity.badRequest().body(errors);
    }

    // Captura erros de permissão (Spring Security)
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("Tentativa de acesso não autorizado: {}", e.getMessage());
        ErrorResponse error = new ErrorResponse(
                "Acesso negado: Não tem permissões para esta ação.",
                HttpStatus.FORBIDDEN.value()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    // Captura falhas de login/credenciais
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentialsException(BadCredentialsException e) {
        log.warn("Falha de autenticação: Credenciais incorretas.");
        ErrorResponse error = new ErrorResponse(
                "Utilizador ou password incorretos.",
                HttpStatus.UNAUTHORIZED.value()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    // Captura erros de conectividade (Ex: Vault, base de dados externa)
    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ErrorResponse> handleResourceAccessException(ResourceAccessException e) {
        log.error("Erro de comunicação externa (SSL/Timeout): {}", e.getClass().getSimpleName());
        ErrorResponse error = new ErrorResponse(
                "O sistema não conseguiu comunicar com os serviços de segurança. Tente novamente.",
                HttpStatus.SERVICE_UNAVAILABLE.value()
        );
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
    }

    // Captura falha total de conexão de rede
    @ExceptionHandler(java.net.ConnectException.class)
    public ResponseEntity<ErrorResponse> handleConnectException(java.net.ConnectException e) {
        log.error("Falha de conexão física/rede: {}", e.getClass().getSimpleName());
        ErrorResponse error = new ErrorResponse(
                "Servidor remoto indisponível. Verifique a sua ligação.",
                HttpStatus.SERVICE_UNAVAILABLE.value()
        );
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
    }


    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public org.springframework.http.ResponseEntity<Void> missingResource() {
        return org.springframework.http.ResponseEntity.notFound().build();
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public org.springframework.http.ResponseEntity<Void> unsupportedMethod(org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        return org.springframework.http.ResponseEntity.status(ex.getStatusCode()).headers(ex.getHeaders()).build();
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> admissionFailure(org.springframework.dao.DataIntegrityViolationException error) {
        if (error.getMostSpecificCause() instanceof java.sql.SQLException sql && "23514".equals(sql.getSQLState())) {
            String reason = String.valueOf(sql.getMessage());
            if (reason.contains("TRAINING_NO_RIGHT"))
                return ResponseEntity.status(409).body(Map.of("message","Sem aquisições disponíveis para outro plano."));
            if (reason.contains("TRAINING_PENDING"))
                return ResponseEntity.status(409).body(Map.of("message", "Já existe um pedido pendente para esta conta."));
            if (reason.contains("TRAINING_ACTIVE_LIMIT") || reason.contains("TRAINING_MONTHLY_LIMIT"))
                return ResponseEntity.status(409).body(Map.of("message", "Atingiu o limite de planos da sua subscrição."));
        }
        return handleException(error);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleException(Exception e) {
        log.error("Erro interno: {}", e.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(Map.of("message", "Erro interno ao processar o pedido."));
    }
}
