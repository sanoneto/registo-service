# Video Studio em DEV

Este percurso é exclusivo do perfil studio-dev e do frontend Vite DEV. Usar uma base sintética isolada. Não apontar para produção. A sessão do Auth, o Gateway, o backend e a faturação precisam de pertencer ao mesmo laboratório. O backend usa o esquema registos e o diário imutável exercise_catalog_change. Não há migrações adicionais.

## Preparação

- Instalar ffprobe no contentor Java. Configurar multipart para ficheiros até 64 MiB, pedidos até 65 MiB e o mesmo limite no proxy.
- Usar o endpoint S3 de teste http://studio-r2:4566 em rede Docker interna, com o bucket privado studio-dev-private. O ensaio usa LocalStack. Não há URL pública nem assinatura entregue ao browser.
- Se vier a existir R2 DEV, confirmar previamente uma identidade exclusiva DEV, permissões restritas ao bucket privado e ausência de domínio público. Configurar studio.endpoint explicitamente e injetar STUDIO_R2_ACCOUNT_ID, STUDIO_R2_ACCESS_KEY e STUDIO_R2_SECRET_KEY da conta de desenvolvimento no servidor. Nunca reutilizar credenciais de produção.
- Garantir espaço temporário para um vídeo por pedido. O processamento do lote é sequencial. Não apagar objetos de revisão para retomar uma importação.

## Entrada

Exportar o vídeo no Flow privado e processar localmente. O browser abre a ferramenta noutra aba. Não há API de geração nem envio automático de dados ao Flow. O ficheiro CSV deve usar UTF-8, separador vírgula e no máximo 100 registos, um por linha.

```csv
exercise_id,exercise_name,filename,review_file,status,duration,sha256
```

Usar o ID e o nome exatos da base de destino. filename é o nome do MP4 final selecionado. review_file é metadado de origem e nunca é aberto como caminho local ou URL. O estado inicial aceite é PENDING_PROFESSIONAL_REVIEW. Duração em segundos com ponto decimal entre 0,5 e 180 e tolerância de 0,1. SHA-256 hexadecimal do MP4 final. H.264 High 4.0, 1920 × 1080, yuv420p, 24 fps e AAC 48 kHz. Exportar com faststart.

## Revisão e recuperação

O diário STUDIO_EVENT preserva cada transição e o responsável. A chave privada é review/v1/{id}/{sha256}.mp4. O bloqueio do exercício serializa as decisões e a repetição do mesmo par não repõe o estado inicial. Corrigir as linhas inválidas e reenviar o lote. Não alterar o ID para contornar uma recusa. Uma falha de transação após escrita no armazenamento pode deixar um objeto privado sem evento. Retomar com os mesmos bytes.

Só um ESPECIALISTA identificado pode promover o vídeo após consulta do ficheiro correto. A interface exige visualização completa e o servidor verifica o comprovativo de pré-visualização do próprio utilizador, a versão e o hash. O comprovativo expira em 30 minutos. Voltar a abrir o candidato se expirar. A reprodução completa por si só não certifica a adequação clínica nem os direitos de utilização.

A reversão repõe a referência anterior apenas se a versão promovida continuar ativa e a revisão não tiver mudado. O histórico mantém-se. Em caso de conflito, atualizar a lista e verificar a intervenção posterior. Os controlos não autorizam pagamentos nem publicação externa.

O piloto 520 não foi importado. O ID não existe na base deste ensaio. A amplitude insuficiente permanece por resolver.


O destino produtivo é studio-prod-private. Para uma conta comum, só definir STUDIO_R2_ALLOW_SHARED_ACCOUNT=true no laboratório após confirmar no fornecedor identidades distintas com acesso exclusivo ao respetivo bucket. O arranque R2 exige acesso ao próprio bucket e HTTP 403 para inventário, bucket geral e bucket do outro ambiente. Uma falha ou 404 impede o arranque. Estes testes complementam a revisão das permissões no fornecedor. LocalStack continua isolado. As importações usam If-None-Match e confirmam o SHA após escrita ou retoma.
