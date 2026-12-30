# Coach DEV — FREE_ONLY

Comando privado para o programador adulto. Não integrar na aplicação nem disponibilizar a utilizadores. Usar apenas os dez exemplos fixos de CoachGeminiPilot. Manter a autorização monetária em zero.

## Antes de executar

Confirmar no Cloud que o projeto Coach não tem conta de faturação e no AI Studio que o modelo de texto continua gratuito. Sem alterações de faturação durante a janela. A verificação é humana, sem consulta automática da API Cloud Billing. Se houver incerteza, parar. Os termos Google exigem serviços pagos ao disponibilizar clientes da API no EEE.

Guardar exclusivamente a chave do projeto no Gestor de Credenciais Windows do utilizador, entrada genérica ProAct.Coach.DEV.FreeOnly, utilizador Coach DEV Synthetic Only. Confirmar a impressão digital SHA-256 completa dos bytes ASCII contra a chave do projeto. Nunca obter a referência da própria entrada a validar. Nenhuma chave em argumentos, variáveis de ambiente, repositório ou relatórios.

## Execução privada

Na raiz do serviço com Java 21 e PowerShell 7, preparar target/classes e o classpath Maven offline em target/free-classpath.txt com dependency:build-classpath. Compilar os fontes Java desta pasta em target/free com target/classes e o classpath Maven. CoachFreeOnlyCheck é offline. CoachFreeLedgerCheck exige uma base coach_test descartável e vazia.

Run-FreeOnly.ps1 requer VerifiedAt (segundos Unix UTC da verificação), Billing UNLINKED e Fingerprint (referência independente). O programa recusa confirmações com mais de 180 segundos, inclusive entre envios. O controlo depende da veracidade da confirmação externa. Não existe conversão automática para pago.

Uma única execução por volume e contentor locais. A chave segue pelo stdin privado do processo Java. A tabela free_only.attempt regista cada reserva antes do envio e aceita apenas custo zero. Qualquer falha interrompe a série. Não apagar nem recriar o volume, mudar o nome ou repetir após falha. O contentor fica parado para auditoria. Para interrupção imediata, parar o processo do executor.

Os resultados medem correspondência exata de índices, ordem e repetições, latência e tokens. O total de saída inclui raciocínio. Não avaliam aconselhamento de saúde. Sem alteração de interface, manuais ou fluxos Training e Nutrition.
