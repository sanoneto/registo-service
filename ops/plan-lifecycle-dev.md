# Ciclo de vida dos planos em DEV

Usar apenas dados sintéticos e uma base isolada. A interface VITE_TRAINING_V1 usa o Gateway, Auth, Billing e registo-horas-service. Confirmar o destino de cada ligação antes de preparar o ambiente.

## Pré-requisitos verificados

- PostgreSQL 15, esquema registos. Na cópia de teste faltavam V15 e V16 apesar de existirem versões posteriores. Validar o histórico Flyway e a presença de training_prescription_assignment e body_measurement. Aplicaram-se as versões originais em falta apenas na cópia, com outOfOrder pontual. Não ativar esta opção globalmente.
- Verificar a leitura das associações e das colunas necessárias ao perfil, leitura e inserção de medições e eventos training_catalog_event e uso das sequências necessárias pelo papel da aplicação. Verificar os privilégios por ambiente sem alargar o acesso ao esquema.
- A configuração validada permite geração determinística V1 com persistência para hipertrofia avançada em ginásio. Pré-visualização, geração comercial, IA externa e importação das propostas editoriais ficaram desligadas.

## Verificação

Criar com durações distintas por dia e consultar a recomendação OPT. Associar apenas após confirmação e avaliação compatível. Confirmar que PENDENTE impede a execução mesmo com estado do plano ATIVO. Atribuir uma data de fim só quando ausente, rever e ativar explicitamente. Confirmar que uma segunda ativação é rejeitada. Verificar num novo início de sessão o estado FINALIZADO, a elegibilidade, a prescrição e as datas no PostgreSQL. O acesso comercial continua independente.

Para reverter o ensaio, voltar aos artefactos anteriores no ambiente DEV e manter a cópia isolada para análise. Não transportar dados de ensaio, privilégios ou configurações locais para produção.
