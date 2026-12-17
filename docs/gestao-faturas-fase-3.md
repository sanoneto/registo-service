# Gestão de Faturas · Consulta e exportações contabilísticas

## Consulta e classificação

O separador **Consultar e exportar** lista faturas confirmadas. Os rascunhos e o estado do arquivo permanecem em **Capturar e rever**. A consulta inclui estado de classificação, incluindo faturas confirmadas por classificar, e permite guardar a categoria sem alterar os valores fiscais. A alteração de categoria fica no histórico de auditoria.

Os intervalos apresentados incluem ambas as datas. O servidor aplica início inclusivo e fim exclusivo no dia seguinte, em datas civis. A consulta aceita intervalos de até cinco anos e paginação até 100 resultados por pedido. A ordenação inclui o identificador como desempate. A ordenação por total agrupa primeiro por moeda. As pesquisas por texto tratam os caracteres especiais de LIKE literalmente.

A lista e os totais usam a mesma especificação e a mesma transação PostgreSQL. Os totais mostram **documentos confirmados em cada moeda**, incluindo notas de crédito com sinal negativo. O valor sem IVA é o total registado menos o IVA documentado. Uma diferença entre IVA total e parcelas conhecidas aparece como **Sem discriminação**, com a base em branco. O relatório não calcula IVA dedutível.

## Endpoints

Base de consulta `/api/v1/empresas/{empresa}/faturas`.

| Método | Caminho relativo | Contrato |
| --- | --- | --- |
| GET | Caminho base | Pesquisa paginada com totais. `inicio` e `fim` são obrigatórios. Aceita `fornecedor`, `nif`, `categoria`, `tipo`, `estado`, `pesquisa`, `pagina`, `tamanho` e `ordem`. |
| GET | `/totais` | Totais e discriminação usando os mesmos filtros. |
| GET | `/{id}` | Dados confirmados, IVA e referências dos originais. |
| PATCH | `/{id}/categoria` | Categoria (até 80 caracteres); valor vazio remove a classificação. Exige permissão de validação. |
| POST | `/{id}/documentos/{documento}/download` | Download autorizado do original após associação à fatura e verificação do SHA-256. |
| POST | `/exportacoes` | Cria o pedido e devolve 202. Corpo com `formato`, `filtro`, `ordem` opcional, `faturas` opcional e opções `csv` opcionais. |
| GET | `/exportacoes` | Até 25 pedidos recentes da empresa. |
| GET | `/exportacoes/{id}` | Estado, autor, período, quantidade, datas e eventual código de falha. |
| GET | `/exportacoes/{id}/download` | URL assinado temporário; devolve 410 quando expira. |

`estado` aceita `CONFIRMADA`, `CLASSIFICADA` e `POR_CLASSIFICAR`. `ordem` aceita `DATA_ASC`, `DATA_DESC`, `NUMERO_ASC`, `NUMERO_DESC`, `FORNECEDOR_ASC`, `FORNECEDOR_DESC`, `TOTAL_ASC` e `TOTAL_DESC`. Omitir a seleção no pedido de exportação inclui os resultados filtrados dentro dos limites. Quando é indicada, todos os identificadores têm de pertencer à consulta autorizada. Os pedidos de exportação exigem permissão de exportação e são revalidados antes da geração e da publicação.

## Formatos

- **Excel.** Apache POI com SXSSF, janela de 45 linhas e temporários comprimidos. O livro contém Resumo, Faturas, IVA, Fornecedores e Categorias. As datas são células nativas. Os montantes são células numéricas quando têm até 15 dígitos significativos, com texto exato para valores que excedam a precisão do Excel. Dados de utilizador são células de texto.
- **CSV.** UTF-8, com configuração de separador de campo, separador decimal, cabeçalho e marca UTF-8. As datas seguem ISO. O separador decimal não pode ser igual ao de campo. Conteúdo textual com prefixo de fórmula é neutralizado. O formato deve ser validado com o contabilista antes de ser importado num programa específico.
- **PDF.** PDFBox, com identificação da empresa, período, data de geração, totais por moeda, discriminação do IVA e faturas paginadas. Usa uma fonte Unicode quando disponível no ambiente. Em fontes sem suporte para um carácter, apresenta um ponto de interrogação. O Excel e o CSV conservam o texto.
- **ZIP.** Inclui os três relatórios, um manifesto JSON e originais em `originais/AAAA/MM/{faturaId}/`. As entradas têm nomes seguros gerados com identificadores do documento. O manifesto usa os nomes exportados e regista identificadores, tamanho, tipo e SHA-256. Cada original é lido em blocos e validado enquanto é copiado. Um documento ausente, alterado ou com tamanho divergente impede a publicação do ZIP.

## Persistência e operação

A V11 acrescenta categoria contabilística, índice de consulta, histórico de exportações e itens associados por chaves de empresa. O pedido guarda uma cópia dos dados consultados e das referências aos originais nessa data. Alterações posteriores de categoria não mudam um lote já criado. Os totais dos ficheiros são calculados a partir desses mesmos itens.

As exportações são assíncronas. A fila persistida usa reservas concorrentes no PostgreSQL e o isolamento por empresa é verificado antes da leitura e antes de publicar o relatório. Por omissão, o serviço admite até 2 000 faturas e 250 MiB por relatório, três pendentes por empresa, uma execução concorrente por instância, reserva de 20 minutos e 24 horas de disponibilidade. O ficheiro final é gerado numa área temporária privada e enviado ao R2 a partir do disco. O heap guarda apenas os metadados limitados e buffers. O ZIP evita uma cópia local de cada original.

Manter `FATURAS_EXPORTACOES_ENABLED=false` até validar a V11 e o bucket fiscal de DEV. Para ativar, configurar esta variável e `FATURAS_R2_ENABLED=true` com as credenciais do bucket fiscal privado na jurisdição UE. Os limites podem ser ajustados com as propriedades Spring:

- `faturas.exportacoes.max-faturas`, `faturas.exportacoes.max-mi-b`, `faturas.exportacoes.fila-empresa`
- `faturas.exportacoes.concorrencia`, `faturas.exportacoes.reserva-minutos`, `faturas.exportacoes.validade-horas`, `faturas.exportacoes.poll-ms`

Um URL de download dura, no máximo, o menor prazo entre a duração de assinatura R2 e a validade restante do relatório. O servidor bloqueia novas ligações após esse prazo. Para libertar armazenamento, configurar uma política de expiração exclusiva do prefixo `relatorios/`, com margem suficiente para a validade escolhida. Esta política é uma operação de ambiente independente. Os originais ficam fora desse prefixo.

## Validações operacionais pendentes

- Validar a V11 com o histórico Flyway do ambiente autorizado. Os testes usam apenas PostgreSQL descartável.
- Validar, em bucket privado real da UE, leitura, escritura, URLs assinados, expiração efetiva e política exclusiva do prefixo de relatórios.
- Confirmar o Tesseract com idioma português no ambiente e testar captura em Android, iPhone e iPad físicos.
- Confirmar com o contabilista o perfil de importação CSV e os procedimentos de arquivo fiscal. Conservar os originais em papel até validação desse procedimento.

### Referências de implementação

- [Apache POI SXSSF](https://poi.apache.org/components/spreadsheet/how-to.html#sxssf)
- [Apache POI 6.0.1](https://poi.apache.org/download.cgi)
- [Políticas de ciclo de vida R2](https://developers.cloudflare.com/r2/buckets/object-lifecycles/)

## Resultado da validação local

- Registos: a suite completa passou 128 testes com PostgreSQL descartável e JaCoCo. Foram também executados seis testes dirigidos aos formatos e à assinatura R2, incluindo o teste adicional de validade de relatórios.
- Cobertura no package faturas: 84,0% das linhas e 64,8% das decisões, considerando as três fases. Utilitários frontend de períodos: 91,30% das linhas e 95,00% das decisões. Esta última medição não inclui componentes React.
- Frontend: 51 testes aprovados, build concluído e lint sem erros. O aviso existente em ExerciseItem.tsx e o aviso de tamanho de blocos Vite continuam visíveis.
- Browser: validação em computador e móvel com API simulada. Abrangeu seleção entre páginas, alteração do trimestre, detalhe, estado assíncrono e navegação para a captura da Fase 2. O fluxo de revisão e confirmação da Fase 2 e a abertura do Orçamento Mensal também foram verificados em computador, móvel e tablet.
- Consumo: ensaio com 2 000 linhas e um original sintético pouco compressível de 96 MiB. Gerou um ZIP de 96,1 MiB em 2,50 a 2,83 s decorridos e 3,75 a 4,58 s de CPU acumulada da JVM em duas execuções. O heap inicial foi de 69,6 a 70 MiB, com pico amostrado entre 86,0 e 91,6 MiB, com limite JVM de 128 MiB. A medição cobre geração local e não inclui upload real, latência R2 ou RSS do processo.

Os exemplos Excel, CSV, PDF e ZIP são gerados por GeradorRelatoriosTest com dados sintéticos e verificações de tipos de célula, texto, reconciliação, manifesto e SHA-256. Para obter cópias, fornecer `-Dfaturas.exemplos.dir=<diretório-local>` numa execução dirigida do teste.
