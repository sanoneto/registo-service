# Gestão de Faturas — Fase 4

## Contratos e autorização

| Operação | Endpoint | Autorização |
| --- | --- | --- |
| Consultar ou guardar preferências | `GET`, `PUT /api/v1/empresas/{empresa}/faturas/configuracao-envios` | Proprietário. `GET` aceita `paginaAlteracoes`, desde zero |
| Adicionar destinatário | `POST /api/v1/empresas/{empresa}/faturas/destinatarios` | Proprietário |
| Atualizar nome ou desativar | `PATCH`, `DELETE /api/v1/empresas/{empresa}/faturas/destinatarios/{id}` | Proprietário |
| Definir principal ou renovar verificação | `POST /api/v1/empresas/{empresa}/faturas/destinatarios/{id}/{principal,verificacao}` | Proprietário |
| Listar destinatários verificados | `GET /api/v1/empresas/{empresa}/faturas/envios/destinatarios` | Permissão `ENVIAR` |
| Pré-visualizar ou autorizar envio | `POST /api/v1/empresas/{empresa}/faturas/envios/resumo`, `POST /api/v1/empresas/{empresa}/faturas/envios` | Permissão `ENVIAR`. A confirmação corresponde ao resumo validado novamente no servidor |
| Histórico | `GET /api/v1/empresas/{empresa}/faturas/envios?pagina=0` | Permissão `ENVIAR` |
| Aprovar, reenviar ou revogar | `POST /api/v1/empresas/{empresa}/faturas/envios/{id}/{aprovacao,reenvio,revogacao}` | Permissão `ENVIAR` |
| Reconciliar tentativa incerta | `POST /api/v1/empresas/{empresa}/faturas/envios/{id}/convites/{convite}/reconciliacao` | Proprietário, mediante confirmação no prestador e referência auditada |
| Verificar o e-mail ou obter sessão | `POST /api/v1/contabilista/{verificacao,desafio,sessao}` | Prova de verificação, convite ou convite acompanhado do código, conforme a operação |
| Consultar lote | `GET /api/v1/contabilista/lote` | Sessão do convite em `Authorization: Bearer` |
| Obter URL temporário | `POST /api/v1/contabilista/relatorios/{formato}/download`, `POST /api/v1/contabilista/originais/{id}/download` | Sessão do convite e recurso abrangido pelo lote |
| Reservar mensagem, guardar resultado ou importar evento | `POST /internal/faturas/email/{id}/{reclamar,resultado}`, `POST /internal/faturas/email/evento` | Rede privada e chave partilhada em `X-Proact-Email-Key` |
| Receber evento Resend | `POST /api/v1/webhooks/resend/faturas` | Assinatura dos bytes originais e janela temporal de cinco minutos. O PostgreSQL deduplica pelo identificador do evento |

A área de gestão exige JWT válido também em chamadas diretas ao serviço. O destinatário confirma o acesso à caixa de correio por uma ligação de verificação e, por convite, por um código de uso único. Esta verificação comprova o controlo do e-mail. A empresa continua responsável por associar o endereço ao contabilista autorizado.

## Execução e limites

- O PostgreSQL usa a migração Flyway aditiva V12 no esquema `registos`. A chave de período automático é única por empresa. A criação do lote e a escolha dos relatórios são transacionais. A outbox guarda preparação, estado e tentativas. O RabbitMQ transporta o identificador da mensagem na fila durável `proact.faturas.email.v1`.
- Lisboa define o fecho dos períodos e datas de envio. O dia configurado é limitado ao último dia do primeiro mês após o fecho. A agenda verifica o último período fechado. Períodos anteriores que ficaram por tratar durante uma indisponibilidade prolongada podem ser enviados manualmente. Os registos após o fecho aparecem no resumo e podem seguir em lotes complementares.
- A seleção congela o conjunto de faturas, a classificação, os originais e os totais por moeda. Uma fatura confirmada mantém os dados fiscais imutáveis no fluxo atual. A reclassificação pode justificar novo envio. Uma nota de crédito é um documento fiscal autónomo. O reenvio explícito preserva o lote original e substitui os convites anteriores.
- A reclamação da mensagem é exclusiva. Uma rejeição explícita por limite do prestador admite até três tentativas com atraso e a mesma chave de idempotência. Uma resposta incerta aguarda um webhook correlacionado ou reconciliação pelo proprietário. Confirmar no Resend se a mensagem foi aceite antes de autorizar qualquer novo envio. Aceitação, entrega, abertura de sessão e pedido de URL têm estados distintos. [Idempotência do Resend](https://resend.com/docs/dashboard/emails/idempotency-keys) · [Verificação de webhooks](https://resend.com/docs/webhooks/verify-webhooks-requests)
- Os convites têm até 12 horas, limitadas pelo prazo dos relatórios. A sessão dura até 20 minutos, os códigos até 10 minutos. São permitidos até cinco erros por código e três pedidos de código por hora, com intervalo mínimo de um minuto. O browser guarda a sessão em memória. Os originais são conferidos por SHA-256 antes de emitir uma ligação curta. Uma revogação impede novas autorizações de acesso. Um URL já emitido mantém a sua validade até expirar. [URLs assinados do R2](https://developers.cloudflare.com/r2/api/s3/presigned-urls/)
- Os limites predefinidos incluem 2 000 faturas por envio, 10 destinatários ativos por empresa, 250 MiB por relatório temporário, uma exportação concorrente por processo, um OCR concorrente e dois documentos em processamento por processo. Para cada página de OCR, o tempo predefinido é quatro segundos e o limite de endereço virtual em Linux é 512 MiB quando `prlimit` está disponível. O limite de relatórios pendentes admite os quatro formatos de um lote quando necessário.

## Variáveis a configurar

| Componente | Variáveis e validações |
| --- | --- |
| registo-horas-service | `FATURAS_ENVIOS_WORKER_ENABLED` e `FATURAS_EXPORTACOES_ENABLED` começam desativadas. Configurar `FATURAS_URL_PORTAL`, o segredo aleatório `FATURAS_CHAVE_TOKENS` e `FATURAS_EMAIL_CHAVE_INTERNA`. Usar segredos distintos, fortes, exclusivos por ambiente |
| Armazenamento no registo-horas-service | `FATURAS_R2_ENABLED`, `FATURAS_R2_ACCOUNT_ID`, `FATURAS_R2_BUCKET`, `FATURAS_R2_ACCESS_KEY`, `FATURAS_R2_SECRET_KEY`, `FATURAS_R2_URL_SEGUNDOS` (120 por defeito) |
| Limites do registo-horas-service | `faturas.exportacoes.*`, `faturas.envios.cron`, `faturas.envios.outbox-ms`, `faturas.envios.preparacao-ms`, `FATURAS_LIMITES_EXECUTAVEL_OCR` e `FATURAS_LIMITES_IDIOMA_OCR` |
| email-service | `FATURAS_EMAIL_WORKER_ENABLED` começa desativada. `FATURAS_EMAIL_CHAVE_INTERNA` igual à do registo-horas-service. Configurar `FATURAS_RESEND_WEBHOOK_SEGREDO`, remetente verificado no Resend e a chave de API existente para esse ambiente. Confirmar `URI_REGISTO_HORAS` e a ligação RabbitMQ |
| gateway e frontend | Gateway com `URI_REGISTO_HORAS`, `URI_MAIL_SERVICE` e origens CORS estritas. Frontend com `VITE_API_URL` a apontar para o gateway e rota `/contabilista` servida pela SPA. O webhook Resend aponta para a rota HTTPS pública exata no gateway |

## Verificações antes do piloto

- [ ] Autorizar o piloto e identificar a empresa, proprietários, contabilista, responsáveis pela recuperação e janela de execução.
- [ ] Confirmar por ambiente um bucket fiscal dedicado e privado com jurisdição UE, sem domínio público. Testar permissões mínimas das credenciais do backend, upload, download, assinatura, expiração e SHA-256 de amostras. [Jurisdição R2](https://developers.cloudflare.com/r2/reference/data-location/) · [URLs assinados R2](https://developers.cloudflare.com/r2/api/s3/presigned-urls/)
- [ ] Rever a retenção de relatórios temporários. Limitar a regra de expiração ao prefixo `relatorios/` e manter originais fora de qualquer eliminação automática. Confirmar um lote expirado, um original válido e um restauro auditado. [Ciclo de vida de objetos R2](https://developers.cloudflare.com/r2/buckets/object-lifecycles/)
- [ ] Conferir checksums e sequência Flyway com o histórico real. Guardar uma cópia consistente do PostgreSQL e inventário dos objetos antes de aplicar alterações. Ensaiar restauro e reconciliação de ficheiros e metadados num ambiente isolado.
- [ ] Validar o Tesseract em português na imagem final, com PDFs digitalizados e fotos representativas. Verificar reconhecimento em diferentes condições de iluminação, concorrência, timeout e memória. Testar permissões e captura de câmara, orientação, retoma e ficheiros grandes em Android, iPhone e iPad físicos.
- [ ] Validar os quatro formatos com o contabilista e a importação no seu software. Conferir notas de crédito, moedas, totais, IVA documentado, manifestos, originais e cálculos fiscais. Autorizar um envio expresso para uma caixa de ensaio. Confirmar entrega pelo webhook, código, histórico, expiração e revogação.
- [ ] Aprovar a política de conservação e a rotina de leitura, cópia, recuperação e exportação para inspeção. O artigo 52.º do CIVA estabelece, em regra, dez anos civis subsequentes e prevê uma contagem específica para certos registos. Confirmar os prazos e requisitos aplicáveis com o contabilista. Manter o papel até validação explícita da desmaterialização, legibilidade, integridade, conservação e, quando aplicável, intervenção de terceiros, nos termos dos artigos 23.º e 24.º do Decreto-Lei n.º 28/2019. [Artigo 52.º do CIVA](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/codigos_tributarios/civa_rep/Pages/iva52.aspx) · [Decreto-Lei n.º 28/2019](https://info.portaldasfinancas.gov.pt/pt/atualidades/legislativa/Paginas/Decreto_Lei_28_2019.aspx) · [Ofício-circulado 30213](https://info.portaldasfinancas.gov.pt/pt/atualidades/instrucoesadmin/Paginas/Oficio_Circulado_30213_2019.aspx)
- [ ] Rever privacidade dos dados fiscais e de contacto. Confirmar que os logs e sistemas de monitorização omitem credenciais, corpos, códigos e URLs assinados. Observar tamanho e idade da outbox, reservas antigas, resultados incertos, rejeições, entregas, volume de R2, tempo de OCR, CPU, RSS e custos.
- [ ] Depois de autorizada a execução, aplicar a sequência acordada de versões com os workers desativados. Confirmar as rotas privadas/públicas, o consumidor e o webhook antes de ativar o produtor. Manter a automatização por empresa desligada durante o ensaio manual. Para rollback, suspender novas publicações e reservas, conservar V12 e a outbox e reconciliar tentativas em curso antes de voltar a ativar. A reversão da aplicação preserva o arquivo fiscal e os relatórios existentes.

## Verificação local e medição

A regressão usou PostgreSQL 15 descartável, iniciado em `127.0.0.1`, com a V8 simulada e migrações V9–V12. Para repetir os testes de persistência, usar uma base descartável `faturas_fase1_test` e passar a porta local em `-Dfaturas.pg.port`. A suite de e-mail aceita uma porta de broker descartável em `-Dfaturas.rabbit.port`. O fluxo do prestador usa apenas um servidor HTTP local e dados sintéticos. O teste de browser usa Edge e dados simulados em 1330, 820 e 412 px.

A carga combinada foi medida em Java 21 num contentor Linux limitado a dois vCPU, com heap máximo de 192 MiB e Tesseract 5.5.0 com o idioma português. Cada execução processou quatro páginas sintéticas, um ZIP de 2 000 faturas e 96 MiB de originais em streaming, e 160 pedidos HTTP de leitura com quatro clientes concorrentes. Em três execuções, o tempo decorrido foi de 6,87 a 8,00 s, o CPU total do contentor foi de 11,39 a 13,48 segundos de CPU e o pico de memória global foi de 426,35 a 431,87 MiB, incluindo memória nativa e cache de ficheiros. O pico de heap ficou entre 47,86 e 48,09 MiB. A carga HTTP foi um servidor embutido a serializar dados do lote. Os resultados não incluem o gateway, o PostgreSQL, o RabbitMQ ou serviços externos no mesmo contentor e não substituem a medição do piloto.

O ensaio local confirma a disponibilidade funcional do OCR com parâmetros de idioma português. Ficam por validar a qualidade com amostras representativas, a imagem final, o R2 da empresa, os dispositivos físicos e a integração com a conta real Resend.
