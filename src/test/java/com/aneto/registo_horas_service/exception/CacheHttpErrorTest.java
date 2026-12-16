package com.aneto.registo_horas_service.exception;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class CacheHttpErrorTest {
    @Test
    void internalCacheAndTypeFailuresAreSanitizedButClientErrorsRemainBadRequests() throws Exception {
        var mvc = standaloneSetup(new Stub()).setControllerAdvice(new GlobalExceptionHandler()).build();

        for (String endpoint : new String[]{"/type", "/cache", "/db"}) {
            mvc.perform(get(endpoint))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Erro interno ao processar o pedido."));
        }
        mvc.perform(get("/input")).andExpect(status().isBadRequest());
    }

    @RestController
    static class Stub {
        @GetMapping("/type")
        void invalidRuntimeType() {
            throw new ClassCastException("Internal type information");
        }

        @GetMapping("/cache")
        void badCacheEntry() {
            throw new SerializationException("Internal cache information");
        }

        @GetMapping("/db")
        void databaseError() { throw new org.springframework.dao.InvalidDataAccessResourceUsageException("private SQL"); }

        @GetMapping("/input")
        void invalidInput() {
            throw new IllegalArgumentException("Invalid input");
        }
    }
}
