# Revisão de cobertura · Hybrid V2 · DEV

Aceder como especialista em http://127.0.0.1:41990/planos/revisao-exercicios no computador DEV. Não é preciso exportar ficheiros. O painel mantém os pareceres originais e o histórico de cada decisão na base proact_lab, esquema hybrid_review_dev. Nunca utilizar estas ferramentas ou este conjunto de dados em produção.

## Rever uma vez

1. Filtrar por P1. O lote 01 separa a revisão técnica das 18 aprovações editoriais existentes. O lote 02 propõe três variantes ainda sem ID. O lote 03 inclui alternativas e pares a avaliar. P2 e P3 são opções adicionais, sem obrigação de aprovação integral.
2. Ler a origem, o material necessário, a execução, as divergências e o impacto. A contagem refere casos com pelo menos um requisito coincidente. Há sobreposição e requisitos adicionais. O valor não estima o número de planos completos.
3. Escolher as opções em português. Remover com × valores inválidos ou indevidos. Os campos assinalados exigem atenção antes da aprovação. Em Capacidade funcional, selecionar apenas o que está fundamentado. Nas restrições clínicas, escolher a condição e a ação e indicar o motivo. Preservar as regras obrigatórias. Se faltar uma opção, deixar pendente. Ausência de informação não significa ausência de restrições ou de material. Não incluir dados pessoais. Após a confirmação da gravação, o painel avança para a próxima ficha pendente do filtro. Para aprovar uma correção, abrir a ficha corrigida e confirmar separadamente.
4. Guardar a correção, ler novamente e decidir individualmente. As fichas sem correspondência fiel ficam pendentes. Se houver conflito de versões, recarregar e verificar a revisão atual antes de repetir. Rejeitar uma alteração técnica não elimina a aprovação da ficha de origem.
5. A aprovação é um parecer técnico. Não publica vídeo, não confirma tolerância individual e não concede autorização de execução. OPT 5 exige observação da variante rápida pelo especialista para a pessoa e revisão exatas.

## Integração condicionada

A vista technical_approved lê apenas a última decisão aprovada ligada à revisão editorial e à identidade atuais. Revalidar também os metadados no serviço Java, equipamentos, códigos clínicos, vídeo, vigência, elegibilidade e autorização antes de qualquer promoção. Não escrever diretamente o estado VERIFIED. Não adicionar IDs de propostas sem identidade ao perímetro ativo. Manter a versão anterior para reversão.

Executar uma só matriz após a revisão. Comparar as mesmas 120 chaves por fase, objetivo, nível e equipamento. Preservar os oito casos completos e distinguir bloqueios clínicos, dados insuficientes e limites da pesquisa. Validar o circuito real de associação, revisão, ativação, execução e renovação com conta sintética. A redução de massa gorda e o treino cardiovascular requerem validação própria fora da matriz histórica.

## Fontes dos novos gestos

[Mayo Clinic · pressão abdominal unilateral](https://www.mayoclinic.org/healthy-lifestyle/fitness/in-depth/core-strength/art-20546851), [NHS · flexão à parede](https://www.nhs.uk/live-well/exercise/strength-exercises/) e [Versus Arthritis · banda elástica](https://versusarthritis.org/media/plxdtzeu/versus-arthritis-resistance-band-exercise-sheet-upper-body-1.pdf#page=2). As classificações OPT são propostas locais sujeitas a revisão.

## Operação local

Artefactos exclusivos da área isolada de validação. O painel utiliza TechnicalFields.tsx, technicalOptions.ts e technical.css e substitui PilotReview.tsx e exerciseReviewRoute.ts apenas na cópia local do painel piloto. Executar no modo piloto com a origem local indicada. O serviço lê o frontend em /dist e o acesso PostgreSQL do ambiente do contentor. O perfil de especialista é verificado pelo Gateway DEV. Não expor a porta fora do loopback.

A preparação reutiliza a estrutura local de hybrid e editor-live/catalog786. Não distribui as fichas nem os pareceres. Requer o lote inicial review30-v1, a vista catalog30 e os instantâneos locais de identidade, pareceres, propostas, entradas do motor e lacunas. O SQL de recuperação é exclusivo da base proact_lab. Não executar como migração de produção. Para reverter o painel, repor o servidor e o frontend anteriores mantendo o esquema, os eventos e os IDs reservados.
