# Gestão de Faturas · Captura, revisão e arquivo

## Utilização

Em Dashboards, abrir Gestão de Faturas e escolher uma empresa. A página só mostra as empresas e permissões devolvidas pela API. A câmara usa os mesmos utilitários de leitura do Orçamento Mensal, com captura explícita de cada página. Em dispositivos sem acesso à câmara, usar o seletor de ficheiros ou a captura nativa. O browser precisa de um contexto seguro para leitura em tempo real. A captura arquiva o JPEG produzido no momento da fotografia. Um ficheiro importado é arquivado byte a byte.

Cada importação corresponde a uma fatura, com um PDF multipágina ou vários ficheiros de imagem, pela ordem escolhida. O backend identifica o formato, revalida o QR e procura também QR nas páginas importadas. O PDFBox lê o texto incorporado. O OCR local só é tentado quando faltam dados centrais. A interface mostra sugestões, divergências e campos obrigatórios em falta. A confirmação explícita é necessária para o registo fiscal. Se o Tesseract estiver indisponível, a revisão manual continua a funcionar.

## API

Base `/api/v1/empresas/{empresa}/faturas/importacoes`. A autorização por empresa é verificada inclusive quando o serviço é chamado diretamente. `VALIDAR` permite importar, retomar e confirmar. `CONSULTAR` permite consultar e pedir pré-visualizações ou originais.

| Método | Caminho relativo | Contrato |
| --- | --- | --- |
| GET | Caminho base | Até 25 importações recentes. |
| POST | Caminho base | Multipart com os ficheiros `documentos` pela ordem desejada e um campo `qr` opcional. |
| GET | `/{id}` | Estado, extração, documentos e número de páginas. |
| POST | `/{id}/retoma` | Multipart, com os mesmos originais em `documentos` quando ainda estiverem em falta. |
| POST | `/{id}/confirmacao` | Dados fiscais revistos. Valores monetários decimais em JSON, incluindo representação textual para preservar a precisão no cliente. |
| GET | `/{id}/documentos/{documento}/preview?pagina=0` | Imagem rasterizada, com página indexada a zero. |
| POST | `/{id}/documentos/{documento}/download` | URL assinado temporário para transferência do original. |

## PostgreSQL e R2

A V10 é aditiva. Cada importação tem originais, uma sequência de páginas e um histórico de eventos. A intenção de arquivo é gravada antes da primeira escrita em R2. Se a escrita ou validação falharem, o estado fica disponível para retoma. A reapresentação só aceita os hashes registados. A gravação condicional impede substituição do objeto existente e a leitura limitada confirma tamanho e SHA-256. Antes do registo definitivo volta a verificar-se a integridade de todos os originais. A transação final grava a fatura, o IVA, o estado dos originais e o evento de confirmação. As restrições de unicidade por empresa resolvem duplicações por ATCUD, identificação fiscal normalizada e SHA-256 definitivo, incluindo pedidos concorrentes. As chaves estrangeiras compostas impedem ligações entre empresas.

Configurar a integração fiscal exclusivamente no backend. O adaptador está desativado por omissão. O provisionamento e a verificação de privacidade do bucket pertencem ao ambiente onde será usado.

| Variável | Valor esperado |
| --- | --- |
| `FATURAS_R2_ENABLED` | `true` quando o bucket dedicado estiver disponível |
| `FATURAS_R2_ACCOUNT_ID` | Identificador da conta R2 |
| `FATURAS_R2_BUCKET` | Bucket privado dedicado, criado na jurisdição `eu` |
| `FATURAS_R2_ACCESS_KEY`, `FATURAS_R2_SECRET_KEY` | Credenciais do backend limitadas ao bucket fiscal |
| `FATURAS_R2_URL_SEGUNDOS` | 120 por omissão, intervalo de 15 a 300 |

O endpoint da API S3 tem o formato `https://<conta>.eu.r2.cloudflarestorage.com`. Manter desativado o acesso público e usar a mesma política de retenção e cópias aprovada para o arquivo fiscal. As pré-visualizações passam pela autorização da API e são devolvidas como PNG. As respostas fiscais usam `Cache-Control: no-store`. O service worker continua a guardar apenas os ficheiros estáticos da aplicação.

## Limites e operação

As propriedades `faturas.limites.*` são configuráveis por ambiente. Por omissão, 9 MiB por ficheiro, 9,5 MiB no total, 8 ficheiros e 12 páginas. Manter estes limites dentro dos limites multipart do Spring e do proxy. O processamento verifica dimensões da imagem, número de páginas, formato e conteúdo ativo conhecido. Confirmações preservam os originais. O sistema não tem um fluxo de eliminação de arquivo definitivo.

O OCR começa com uma execução concorrente por instância, até três páginas por importação, com lado máximo de 2 400 pixels, um thread OpenMP e quatro segundos por página. O trabalho de inspeção e extração tem uma janela de 15 segundos e usa um executor sem fila. O Tesseract usa `por`; o executável e idioma podem ser configurados por `FATURAS_LIMITES_EXECUTAVEL_OCR` e `FATURAS_LIMITES_IDIOMA_OCR`. Instalar o pacote de idioma no ambiente aprovado. Em Linux, com `/usr/bin/prlimit` disponível, o processo fica ainda sujeito ao limite de memória virtual configurado, 512 MiB por omissão, e aos limites de CPU e tamanho de saída. Definir o orçamento de memória do contentor em conjunto com o da JVM.

Num ensaio local com Tesseract 5.5.0 em contentor Linux descartável, uma imagem sintética de 1 600 × 2 200 consumiu 0,33 s decorridos, 0,31 s de CPU e 73 952 KiB de RSS de pico. O ensaio cobre uma página raster legível. PDFs, fotografias difíceis e carga concorrente precisam de medições representativas em DEV.

## Validação

A suite de PostgreSQL usa uma base local descartável, o mesmo pré-requisito documentado na Fase 1. Com `-Dfaturas.pg.port=<porta-local>`, valida migrações V9 e V10 sobre a referência sintética V8, retomada, integridade, isolamento e concorrência. A assinatura é testada localmente com o SDK e a recuperação usa um adaptador em memória. A validação real do bucket e a compatibilidade em equipamentos móveis físicos ficam para o piloto autorizado.

Manter os originais em papel até validação expressa do procedimento legal aplicável. O módulo está preparado para captura e arquivo. O procedimento fiscal da empresa deve ainda validar o plano de arquivo, os controlos de legibilidade e a recuperação de cópias.

## Resultado da validação

- Frontend: 47 testes aprovados, build concluído e lint sem erros. O lint sinaliza um aviso anterior em ExerciseItem.tsx.
- Registos: 117 testes na suite completa com PostgreSQL. Os 26 testes dirigidos também passaram na execução JaCoCo, incluindo os cenários acrescentados de PDF ativo e timeout do OCR.
- Gateway: 14 testes aprovados.
- Cobertura no package faturas: 81,5% das linhas e 61,3% das decisões, nas fases 1 e 2 juntas. Utilitários dadosRevisao.ts: 95,65% das linhas e 83,33% das decisões, sem incluir componentes React.
- Browser: cartão imediatamente depois do Orçamento Mensal, seletor de empresas, acesso só de leitura, multipart, divergências, troca de página e confirmação, verificados em Edge nos tamanhos desktop, móvel e tablet com API simulada.

## Inventário da Fase 2

- Frontend, criados: GestaoFaturas.tsx, CamaraFaturas.tsx, PrevisualizacaoFatura.tsx, RevisaoFatura.tsx, dadosRevisao.ts, GestaoFaturas.css, gestaoFaturasApi.ts e gestaoFaturas.test.mjs. Alterados: App.tsx, DashboardsHub.tsx e Menu.ts.
- Registos, criados: ArquivoFaturasController, ArquivoFaturasService, DadosFiscais, DocumentosFiscais, TesseractLocal, DocumentStorageService, CloudflareR2StorageService, FaturaDocumentosConfig, FaturaLimites, FaturaR2Properties, ArquivoFaturasExceptionHandler e FaturaPedidoException. Os DTOs são ExtracaoFiscal, FaturaFiscal e ImportacaoResponse. Os modelos são AuditoriaFatura, DocumentoFatura, Fatura, FaturaIva e ImportacaoFatura, com os respetivos cinco repositories. Foram acrescentados V10__create_faturas_arquivo.sql, este documento e quatro classes de teste.
- Registos, alterados: pom.xml, application.yaml, EmpresaService e EmpresaPostgresIntegrationTest. O gateway reutiliza o encaminhamento introduzido na Fase 1.
