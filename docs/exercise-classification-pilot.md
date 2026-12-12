# Piloto de classificação assistida

A migração Flyway V6 acrescenta tabelas de propostas e de controlo do limite em registos. Cada proposta guarda o lote, o ID do exercício, a origem, o actor verificado, a data, a versão e os metadados originais à data da proposta. Guarda também a hipótese biomecânica, a justificação, as fontes permitidas, as relações sugeridas e os campos por confirmar. A rejeição deixa rasto no registo.

## Utilização em desenvolvimento

- O administrador pode importar JSON na interface de propostas assistidas. O ficheiro contém um objecto com uma lista proposals. O importador fixa a origem como ASSISTED_SAMPLE.
- O endpoint de geração em lote pode ser ligado num ambiente de testes com catalog.classification.provider-enabled. Está desactivado por omissão. O fornecedor recebe os IDs, nomes e categorias seleccionados, vocabulário de metadados e referências técnicas. Não recebe as referências de vídeo nem perfis pessoais.
- Cada pedido admite até 20 IDs. O limite total é de 20 exercícios distintos por omissão. A transacção bloqueia a linha de controlo antes de validar esse limite e guardar o lote. Elevar catalog.classification.max-distinct permite os lotes seguintes quando forem aprovados, até ao universo de 453.
- A API só aceita referências da lista explícita de NASM, ACSM e NSCA. Incerteza e origem devem acompanhar a proposta. O backend rejeita respostas do fornecedor que não correspondam aos IDs pedidos. Um lote inválido não fica parcialmente guardado.
- As propostas ficam separadas do catálogo oficial. Copiar para o editor não grava; é preciso guardar a proposta no fluxo administrativo já existente e efectuar uma decisão de revisão explícita. A comparação preserva a versão original. Se essa revisão mudou, a interface impede a cópia directa até o revisor comparar com a versão actual.

## Reversão

Recuar os consumidores e manter as tabelas aditivas para conservar as propostas e a auditoria. Antes de retirar V6, exportar o lote e a sua proveniência; usar uma migração compensatória nova que retire exclusivamente as tabelas de propostas e orçamento. A V5 e o catálogo de exercícios permanecem utilizáveis.

## Verificações automáticas na revisão

A preparação assinala campos por preencher, papéis musculares sobrepostos, padrão incompatível com o tipo articular, acções condicionais divergentes e hipóteses OPT que precisam de variante, carga, velocidade, estabilidade, volume e capacidade funcional. Confirma a existência dos IDs e sinaliza ciclos no grafo do lote, inversões de dificuldade e divergências de padrão, plano ou lateralidade. O destino existente fora do lote fica marcado como não avaliado. Sem os dois perfis comparáveis, o sistema não afirma que a relação seja correcta ou incorrecta.

O backend rejeita IDs de fontes não reconhecidos e URLs que não pertençam a essa selecção. A revisão distingue verificação de identidade bibliográfica de suporte para a afirmação. As fontes gerais do piloto não validam a variante do vídeo nem uma contraindicação por condição, pelo que estes pontos ficam expressamente por rever. A lógica de qualidade não atribui VERIFIED. As verificações não usam a idade cronológica como critério de exclusão.
