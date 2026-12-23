# Orçamento mensal • entrega sobre rc39 V43

Gerar o pacote com `node ops/budget44/package.mjs <diretório-novo>`.
O executor externo Flyway 11.7.2 utiliza apenas a pasta sql do pacote montada em /flyway/sql.
O esquema rc39 já contém a entrada de referência 39 e V40–V43. A versão 44
é a única pendente. Não executar a experiência 39.1. Não misturar o classpath da aplicação,
public ou proact_release com a localização deste executor.

Antes da entrega confirmar a imagem e o datasource ativos, validar o manifesto, comparar
os históricos imutáveis e executar preflight.sql com ON_ERROR_STOP. Exigir cópia cifrada
recente, restauro isolado, controlo concorrente das entregas e revisão do estado do serviço.
Atribuir apenas ao papel de migração rc39_migrate LOGIN temporário no laboratório isolado,
CREATE em registos e TRIGGER em public.orcamentos_mensais durante a execução.
A ligação de produção deve manter o mecanismo de autenticação aprovado. Não abrir portas.
Executar migrate e validate com a configuração entregue. Retirar os privilégios temporários
e voltar a NOLOGIN mesmo se a execução falhar. Executar check.sql antes de libertar escritas.

Em caso de falha, interromper a promoção e resguardar edições locais. A migração aditiva
permanece instalada. Não apagar versões, alterar históricos ou voltar ao cliente sem
suporte a revisões. Repor apenas imagens validadas e compatíveis com o estado dos dados.
A cópia de recuperação só deve ser restaurada para uma instância isolada.
