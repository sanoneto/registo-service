# Análise de pratos

POST /api/v1/training/diary/plus/analyses conserva os campos da primeira sugestão para clientes antigos. items contém de uma a vinte sugestões distintas, incluindo a primeira. Cada uma requer revisão. Sem correspondências seguras, usar o catálogo. Um único pedido com reserva prévia e liquidação por fotografia. Sem migração, sem alteração de limites. Publicar o Registo antes do frontend. Reverter o frontend primeiro.

Catálogo USDA FoodData Central SR Legacy 2018-04, CC0. Nomes PT-PT próprios. Por 100 g, nutrientes 1008, 1003, 1005 e 1004 para os 250 IDs FDC de diary-usda-2018.json. Origem https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip SHA256 B80817294B8850530AAEDF2E515C02593B1824F763A0FF356E5C2081643E6FD0.

O Gemini devolve pares de nome e gramas. A referência FDC vem exclusivamente do catálogo do servidor por nome normalizado ou sinónimo explícito. Uma referência é sempre uma aproximação sujeita a revisão. Uma identificação sem correspondência conserva o nome e os gramas com foodId nulo. O diário exige escolher um alimento do catálogo ou remover a sugestão antes de guardar. Os clientes anteriores devem atualizar a página para rever alimentos sem correspondência.

O pedido não inclui o catálogo. A reserva mantém 5000 microeuros e a verificação de segurança do piloto limita o custo máximo calculado a 4500 microeuros antes da chamada, incluindo 1152 tokens de saída. O limite de 150 análises mensais e a janela financeira global permanecem inalterados.
Os 250 registos SR Legacy mantêm-se. Duas aproximações adicionais USDA Branded, verificadas por 100 g na API FDC (203/204/205/208), têm origem própria no histórico. Cebola frita crocante https://fdc.nal.usda.gov/food-details/2186301/nutrients e pão com sésamo https://fdc.nal.usda.gov/food-details/2664378/nutrients. O zero de proteína corresponde ao rótulo. Equivalências PT-PT e inglesas por ID, sem deduzir confeção ou tipo de molho por semelhança textual.
