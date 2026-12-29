# Análise de pratos

POST /api/v1/training/diary/plus/analyses conserva os campos da primeira sugestão para clientes antigos. items contém de uma a vinte sugestões distintas, incluindo a primeira. Cada uma requer revisão. Sem correspondências seguras, usar o catálogo. Um único pedido com reserva prévia e liquidação por fotografia. Sem migração, sem alteração de limites. Publicar o Registo antes do frontend. Reverter o frontend primeiro.

Catálogo USDA FoodData Central SR Legacy 2018-04, CC0. Nomes PT-PT próprios. Por 100 g, nutrientes 1008, 1003, 1005 e 1004 para os 250 IDs FDC de diary-usda-2018.json. Origem https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip SHA256 B80817294B8850530AAEDF2E515C02593B1824F763A0FF356E5C2081643E6FD0.

O Gemini devolve pares de nome e gramas. A referência FDC vem exclusivamente do catálogo do servidor por nome normalizado ou sinónimo explícito. Uma referência é sempre uma aproximação sujeita a revisão. Uma identificação sem correspondência conserva o nome e os gramas com foodId nulo. O diário exige escolher um alimento do catálogo ou remover a sugestão antes de guardar. Os clientes anteriores devem atualizar a página para rever alimentos sem correspondência.

O pedido não inclui o catálogo. A reserva mantém 5000 microeuros e a verificação de segurança do piloto limita o custo máximo calculado a 4500 microeuros antes da chamada, incluindo 1152 tokens de saída. O limite de 150 análises mensais e a janela financeira global permanecem inalterados.
Os 250 registos SR Legacy mantêm-se. Duas aproximações adicionais USDA Branded, verificadas por 100 g na API FDC (203/204/205/208), têm origem própria no histórico. Cebola frita crocante https://fdc.nal.usda.gov/food-details/2186301/nutrients e pão com sésamo https://fdc.nal.usda.gov/food-details/2664378/nutrients. O zero de proteína corresponde ao rótulo. Equivalências PT-PT e inglesas por ID, sem deduzir confeção ou tipo de molho por semelhança textual.
O campo match distingue exact (nome normalizado igual ao do catálogo), approximate (sinónimo, variante, produto de referência ou preparação comparável) e unmatched (revisão obrigatória). Não mede a confiança visual. Bacon grelhado usa como aproximação a referência de bacon de porco frito FDC 168322. Não aplicar a bacon de peru ou a molhos.

O índice semântico local combina conceitos PT-PT e ingleses depois de procurar o nome, a flexão e o corte. A pesquisa não descarta qualificadores desconhecidos, nem atribui nutrientes ao primeiro resultado parcial. Assinaturas ambíguas não resolvem. Queijo cheddar fundido e bacon grelhado usam aproximações. Cebola frita em rodelas sem indicação de panado fica para revisão. Não se alteram os três estados, o guia privado, os PDF, a interface, a chamada Gemini ou as permissões administrativas.

## Receitas e molhos · candidata sem migrações

70 referências suplementares USDA FoodData Central, FNDDS 2021–23 (CC0), de https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_survey_food_csv_2024-10-31.zip
SHA-256 5CCC25EC2777A8982FBB61378A42F415316173EB11E48C9A8BA4CB19F5A4F29C.
diary-fndds-2024.json conserva o FDC ID e o primeiro alias de food.csv. Dados por 100 g de food_nutrient.csv pelos códigos 208 kcal, 203 proteína, 205 hidratos e 204 gordura (g). Traduções próprias. As médias de receitas não identificam composições locais. Nenhuma correspondência automática para receitas regionais sem suporte. Usar os componentes confirmados. O guia privado do piloto cobre a revisão. Os manuais públicos e administrativos não expõem o piloto.

Antes de publicar, reconfirmar versões ativas, backup recuperável, digest, ID no anfitrião e autorização do pin segundo docs/deployment.md. Publicar Registo antes do diário. Verificar saúde, catálogo, quota e erros durante 30 minutos. Não alterar Stripe, rede ou histórico.
Reverter primeiro o frontend para a versão efetivamente anterior (base 3f387d66), depois Registo para a imagem anterior verificada (base 0128699). Preservar os snapshots. A versão anterior não aceita regravar IDs FNDDS novos. Se já houver refeições novas, manter o catálogo compatível ou corrigir em frente antes de voltar a permitir a edição desses itens. Não restaurar dados por cima de novos registos.

## Pizza e formas de apresentação · 328 referências
SR Legacy 2018: FDC 170054 (molho de tomate em conserva) e 172191 (ovo de codorniz cru). FNDDS 2021–23: 2706206, 2710792 e 2707178. Ovo em conserva, brócolos cozinhados e bacon frito são aproximações para nomes sem método. Confirmar sempre a preparação. Não inferir queijo ou molho ocultos.
A chave local 2000000001 não é um FDC ID. Fonte do rótulo EAN 5601002114662, base pré-cozida antes de preparar, por 100 g: https://www.auchan.pt/pt/congelados/padaria-e-pastelaria/massas-e-bases/bases-pre-cozidas-auchan-pizza-3un-375g/2118924.html
O diário guarda apenas as quantidades consumidas após confirmação. Não há migração. Guia privado atualizado. Sem alteração de PDF públicos ou administrativos.
Reversão coordenada para as versões efetivamente ativas antes do corte (bases Training 05f17a2d e Registo ea835d9). Guardar o digest de reversão e confirmar os pins. Não usar as bases antigas indicadas acima. Retirar primeiro a interface de frações. Se houver registos novos preservar a compatibilidade das referências adicionais para edição.

## Revisão das quatro respostas · 334 referências
USDA FNDDS 2021–23, mesma edição e ficheiro acima. Acrescentados FDC 2705862, 2706179, 2710793, 2709579, 2709722 e 2709796. Porco sem corte especificado, chorizo, couve e tomate em conserva são aproximações. O método de confeção continua por confirmar. Não converter salamo em salame ou salmão. Não inferir composição de calulu, purés ou molhos desconhecidos. Se nenhuma referência for utilizável, mostrar N/D. A revisão não altera o fluxo, a ajuda privada, os PDF ou a separação de acessos. Reaproveitar a revisão do diário a7ab3f22.
