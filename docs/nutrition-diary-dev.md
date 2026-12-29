> Histórico da V2. Para a candidata Plus consultar [regras atuais](nutrition-plus-rc.md).

# Diário individual de nutrição · DEV

## Ativação
A base de trabalho usa a V49 de variantes (0326d5c, checksum -310373633). A V50 continua reservada para reversão daquela linha. Aplicar V51 apenas no ambiente sintético de integração, depois de validar a sequência local. Não executar o undo V50 sobre a V51. O arranque com Flyway pode aplicar a migração mesmo com o módulo desligado.

A interface exige VITE_NUTRITION_DIARY=true. No serviço, nutrition.diary.enabled=true e nutrition.diary.verified-adults com UUIDs separados por vírgula e sem espaços. A lista é vazia por omissão. Usar apenas identidades sintéticas de adultos validados. O filtro TrainingBearerIdentity valida a assinatura e a sessão. O TrialExpiryGuard protege /api/v1/training/diary com os direitos PLANOS_TREINOS. O controlador só aceita ROLE_USER e o proprietário da sessão. Sem alteração de subscrições, preços ou delegações.

## Registo e cálculo
Uma refeição por período e dia em Europe/Lisbon. Os alimentos constituem um agregado JSONB com composição, origem, FDC ID, peso e quantidade. Atualização por revisão otimista. Os totais são somados em BigDecimal antes do arredondamento a duas casas. Um nutriente em falta torna o seu total indisponível. Aceitam-se g e kg. Sem densidades comprovadas para alimentos em ml. A água é independente, em ml. As sessões vêm de registos.training_session_observation e não alteram a ingestão.

A versão diary-usda-2018 contém 65 alimentos com descrições PT-PT próprias. Os 260 valores foram comparados com food.csv e food_nutrient.csv do USDA FoodData Central, SR Legacy de abril de 2018, por 100 g de parte edível. Nutrientes 1008, 1003, 1005 e 1004. As descrições e os sinónimos não certificam alergénios. Sem PortFIR, marcas ou fotografias de terceiros.

- [USDA FoodData Central, Agricultural Research Service](https://fdc.nal.usda.gov/)
- [Condições CC0](https://fdc.nal.usda.gov/api-guide/)
- [Arquivo CSV](https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip)
- SHA-256 do arquivo B80817294B8850530AAEDF2E515C02593B1824F763A0FF356E5C2081643E6FD0

## Simulação e privacidade
JPEG ou PNG, até 5 MB, 16 MP e 6000 px por lado. A miniatura é gerada localmente sem metadados. O pedido de simulação só aceita um corpo vazio e uma chave de idempotência UUID. Sugestão fixa, sem avaliação da fotografia. Limites de 10 pedidos por utilizador e 200 globais por dia, serializados em PostgreSQL. O apagamento integral remove também as simulações e liberta a respetiva quota. Separar contabilização e apagamento antes de integrar qualquer fornecedor pago. Sem repetição automática.

O ficheiro JSON exporta refeições e água. O apagamento não afeta Fitness. Antes de um piloto, rever prova de idade, retenção e exportação, consentimento, avaliação de privacidade, contratos, limites e licenças. Sem dados reais ou autorização de produção.

## Reversão e validação
Desativar as duas flags e regressar aos binários anteriores preservando as tabelas. Não apagar dados nem editar o histórico Flyway. O ensaio sintético com Flyway 11.7.2 partiu de uma baseline 49 com um registo de controlo. Um conflito no fim da V51 provocou reversão transacional completa. A execução seguinte e validate passaram, seguidas de zero migrações na repetição. Checksum V51 -1897486478. Não foi ensaiado restauro de dados reais nem downgrade após publicação.
