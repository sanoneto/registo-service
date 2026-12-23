# Orçamento mensal • candidato DEV V39.1

Usar exclusivamente depois de comparar o histórico completo com ops/hours40/expected-v39.tsv.
A produção de referência tem V39 em proact_release e V2 em public. As versões V40 a V43
dos planos pertencem a outra entrega. Não aplicar esta sequência em ambientes que as tenham
instalado, nem executar repair, clean ou outOfOrder. Revalidar os controlos de sequência
dos restantes planos antes de promover a V39.1. O serviço não inicia Flyway automaticamente.

## Antes da entrega

- Verificar a imagem em execução, a compatibilidade das rotas e os digests de reversão no Coolify.
  Isolar a alteração do orçamento sobre a versão efetiva do serviço. Não implantar a main V43 sobre V39.
- Reunir os originais das migrações aplicadas, incluindo V1 com checksum 104023604.
  Confirmar Flyway validate sem ignorar versões em falta, uma única versão pendente e restauro
  isolado de uma cópia cifrada recente com SHA-256 confirmado.
- A migração precisa de CREATE em registos e TRIGGER em public.orcamentos_mensais.
  O papel de execução não deve obter estes privilégios. Usar apenas o processo de migrações
  autorizado. O teste DEV foi executado pelo proprietário da base sintética.
- A tabela existente tem snapshot_json em texto. O arquivo mantém o conteúdo JSON e recusa
  gravações se o documento não admitir conversão. Validar sempre que os documentos são objetos.
- Ensaiar a atualização e a reversão com o serviço anterior. O cliente anterior pode bloquear
  a edição se receber uma revisão desconhecida. Distribuir primeiro o leitor compatível e confirmar
  a atualização das PWA. Manter a verificação de edição por versão durante a reversão.
- Publicar apenas após validação de sessões, endpoints e perfis no ambiente integrado.
  Confirmar limites por titular, visibilidade das revisões, conflitos 412 e documentos duplicados 409.
  Verificar que o papel de utilizador não acede à gestão de NIF.
- Monitorizar durante 30 minutos. Em caso de corrupção ou perda de isolamento, suspender escritas
  pelo mecanismo operacional aprovado e voltar a uma imagem compatível já validada.
  Não apagar tabelas, versões ou regras. Restaurar apenas em destino isolado para reconciliação.

## Catálogo

A primeira carga contém 325 NIF coletivos portugueses com dígito de controlo válido.
A identificação foi feita pelo par NIF e nome da lista Portugal 2030 de novembro de 2026,
cruzado por denominação normalizada unívoca com o código PME Líder e o CAE do IAPMEI.
As fontes, referências e CAE estão na migração. A categoria é uma sugestão pela atividade,
não uma validação do produto. Uma alteração administrativa conserva a fonte anterior.
As preferências da conta e as classificações explícitas são prioritárias.

## Teste isolado

O teste OrcamentoRevisionsTest usa BUDGET_DEV_39=isolated apenas com PostgreSQL local descartável
em 127.0.0.1:55439, base budget_dev com o esquema sintético V39 e a migração V39.1.
O teste de concorrência usa a base descartável qr_test do mesmo laboratório.
Nunca definir estas opções contra bases partilhadas.

## Ensaio da sequência com os planos

Em Docker Desktop local, executar ops/budget39/test-chain.ps1. O laboratório
descartável usa o esquema DEV V39 sem dados de clientes, a versão 39.1 e,
apenas depois de validar o arquivo e retirar as permissões temporárias, V40–V43.
O controlo check-chain.sql exige as seis entradas do ensaio com os checksums
esperados. O ensaio dos planos sem orçamento permanece independente e inalterado.
Não utilizar a baseline de laboratório em produção.
