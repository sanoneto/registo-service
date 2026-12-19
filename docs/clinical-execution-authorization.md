# Autorização da execução de planos de treino

Nas rotas de treino e de gestão de planos, o serviço verifica o token assinado e usa a identidade e as permissões daí resultantes. O gateway deve encaminhar o token Bearer original nessas rotas. A mesma chave de validação já utilizada para os JWT da ProAct deve ser disponibilizada ao serviço através de `JWT_SECRET`, no gestor de segredos do ambiente. A ausência da configuração resulta em rejeição das chamadas abrangidas.

## Publicação e execução

- Uma gravação de sessão ou progresso exige conta associada, correspondência com o titular e identificação explícita do plano. As cargas enviadas como `weight` e a forma legada são aceites no pedido de progresso.
- Um plano que requer revisão clínica só é executável com revisão atual atribuída ao especialista responsável e publicação em `FINALIZADO`. Uma nova revisão volta a colocar o plano em `PENDENTE`. A alteração de titular invalida a revisão anterior.
- As revisões da política anterior continuam no histórico. Só uma nova revisão autenticada ao abrigo da versão 2 permite a execução. A consulta de planos e do histórico próprio mantém-se disponível.
- As decisões de autorização usam a versão atual em PostgreSQL, protegida por locks durante a gravação. Uma cópia S3 atrasada não é fonte de autorização. A consulta normal mantém a capacidade existente de recuperar um plano legado do S3.

## Integração coordenada

Validar e disponibilizar primeiro a versão compatível do gateway. Antes de ativar o backend num ambiente, confirmar que o gateway encaminha o Bearer e que o backend recebe a configuração JWT correta por meio do gestor de segredos. Verificar no ambiente de teste um plano publicado e uma chamada rejeitada sem revisão. Nenhuma destas etapas pressupõe migração da base ou intervenção em produção.
