# Coach DEV — FREE_ONLY

Comando privado para o programador adulto. Não integrar na aplicação nem disponibilizar a utilizadores. Usar apenas os dez exemplos fixos de CoachGeminiPilot. Manter a autorização monetária em zero.

## Antes de executar

Confirmar no Cloud que o projeto Coach não tem conta de faturação e no AI Studio que o modelo de texto continua gratuito. Sem alterações de faturação durante a janela. A verificação é humana, sem consulta automática da API Cloud Billing. Se houver incerteza, parar. Os termos Google exigem serviços pagos ao disponibilizar clientes da API no EEE.

Guardar exclusivamente a chave do projeto no Gestor de Credenciais Windows do utilizador, entrada genérica ProAct.Coach.DEV.FreeOnly, utilizador Coach DEV Synthetic Only. Confirmar a impressão digital SHA-256 completa dos bytes ASCII contra a chave do projeto. Nunca obter a referência da própria entrada a validar. Nenhuma chave em argumentos, variáveis de ambiente, repositório ou relatórios.

## Execução privada

Na raiz do serviço com Java 21 e PowerShell 7, preparar target/classes e o classpath Maven offline em target/free-classpath.txt com dependency:build-classpath. Compilar os fontes Java desta pasta em target/free com target/classes e o classpath Maven. CoachFreeOnlyCheck é offline. CoachFreeLedgerCheck exige uma base coach_test descartável e vazia.

Run-FreeOnly.ps1 requer VerifiedAt (segundos Unix UTC da verificação), Billing UNLINKED e Fingerprint (referência independente). O programa recusa confirmações com mais de 180 segundos, inclusive entre envios. O controlo depende da veracidade da confirmação externa. Não existe conversão automática para pago.

## Fase 3.5 — preparação conversacional

Sem autorização para executar nesta etapa. Uma execução futura exige nova autorização, recompilação incluindo CoachPilotHttps e CoachConversation, verificação do escalão e da faturação, e a opção explícita -Conversation35. O lançador só aceita o contentor original parado e o volume esperado. A chave segue por stdin privado. A tabela free_only.attempt tem de conter SINGLE e REPEATS sem confirmação e PAIR, SHORT e LEGS aceites, por esta ordem de posições 1 a 5 com REPEATS na quinta. Nenhuma linha antiga é alterada. Cada entrada nova ocupa uma única posição de 6 a 10. Falha ou reinício após reserva bloqueia nova execução. Não recriar o volume.

O executor verifica a impressão digital dos cinco casos antes de cada envio. Só envia a pergunta, o contexto sintético e as instruções fixas. A resposta é um rascunho privado de até 120 palavras. A validação automática verifica estrutura, consumo, termos de risco, números e referências ao cenário. Não prova correção semântica, segurança clínica ou naturalidade. O estado accepted só significa validação técnica. Nenhuma resposta segue para clientes, ferramentas ou prescrições. Rever os textos apresentados na consola privada, sem os publicar automaticamente.

CoachRecoveryCheck reproduz offline uma IOException do descodificador anterior com metadados thoughtSignature. A assinatura textual não vazia é ignorada, sem registo ou reutilização. O conteúdo continua sujeito à validação estrita. Não há evidência suficiente para atribuir a falha histórica a essa causa. CoachHttpCheck cobre códigos HTTP e tipo de conteúdo. O executor reporta apenas fase, categoria e código HTTP quando aplicável. Não registar exceções brutas, cabeçalhos, respostas nem segredos.

Coach35Check testa a fase 3.5 offline com PostgreSQL descartável. Aplicar a grelha em avaliacao-pt-PT.md. O total de saída inclui raciocínio. Sem alteração da interface, manuais ou fluxos Training e Nutrition.
