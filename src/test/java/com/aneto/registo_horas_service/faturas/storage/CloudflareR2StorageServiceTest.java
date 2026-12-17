package com.aneto.registo_horas_service.faturas.storage;

import com.aneto.registo_horas_service.faturas.config.FaturaR2Properties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CloudflareR2StorageServiceTest {
    @Test
    void assinaOfflineApenasEmEndpointEuropeuComPrazoCurtoEAnexo() {
        var config = new FaturaR2Properties("0".repeat(32), "fixture-faturas", "fixture-key", "fixture-secret", 120);
        try (var storage = new CloudflareR2StorageService(config)) {
            var url = storage.assinarDownload("id-opaco/id-original");
            assertEquals("https", url.getScheme());
            assertEquals("0".repeat(32) + ".eu.r2.cloudflarestorage.com", url.getHost());
            assertEquals("/fixture-faturas/id-opaco/id-original", url.getPath());
            assertTrue(url.getQuery().contains("X-Amz-Expires=120"));
            assertTrue(url.getQuery().contains("response-content-disposition=attachment"));
            assertTrue(url.getQuery().contains("X-Amz-Signature="));
        }
    }

    @Test
    void assinaRelatorioComPrazoRestanteERecusaPrefixoDosOriginais() {
        var config = new FaturaR2Properties("0".repeat(32), "fixture-faturas", "fixture-key", "fixture-secret", 120);
        var id = new java.util.UUID(0, 1);
        String chave = "relatorios/" + id + "/" + id + "/" + id + ".zip";
        try (var storage = new CloudflareR2StorageService(config)) {
            var url = storage.assinarRelatorio(chave, "faturas-proact.zip", java.time.Duration.ofSeconds(17));
            assertTrue(url.getQuery().contains("X-Amz-Expires=17"));
            assertTrue(url.getQuery().contains("filename=\"faturas-proact.zip\""));
            assertThrows(DocumentStorageService.StorageException.class, () -> storage.assinarRelatorio(id + "/original.pdf",
                    "faturas-proact.zip", java.time.Duration.ofSeconds(17)));
        }
    }

    @Test
    void rejeitaPrazoAcimaDoLimiteAntesDeCriarCliente() {
        assertThrows(IllegalArgumentException.class, () -> new CloudflareR2StorageService(
                new FaturaR2Properties("0".repeat(32), "fixture-faturas", "fixture-key", "fixture-secret", 999)));
    }
}
