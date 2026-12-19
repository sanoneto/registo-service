# Personalização controlada de planos

A Fase 6 acrescenta uma pré-visualização opcional. O plano inicial continua a ser produzido e validado pelo motor Java. A IA funciona sobre uma lista reduzida de alternativas e frases pré-aprovadas. Todas as decisões de dose, protocolo, elegibilidade, progressão, recuperação e segurança clínica continuam no backend.

## Arquitectura

| Componente | Responsabilidade |
|---|---|
| PrescriptionOrchestrator | Gera a prescrição de referência e fornece a leitura actual do catálogo elegível. A validação após a chamada ao fornecedor usa uma nova transacção de leitura. |
| ExerciseRanker | Prepara até três alternativas verificadas para cada posição. Usa metadados compatíveis, evita exercícios já presentes no dia e ordena por pontuação determinística com desempate por ID. |
| AiPersonalizationGateway | Envia só o contrato tipado, sem ferramentas. Valida o JSON, limita tempo, tentativas e consumo, e devolve métricas sem guardar os corpos. |
| ControlledAiPersonalizationService | Aceita apenas permutações completas dos IDs autorizados. Aplica no máximo três substituições de ID por pré-visualização. Mantém posição, séries, repetições, carga relativa, cadência, fases e descanso. |
| PrescriptionValidator | Verifica novamente catálogo actual, revisão profissional, elegibilidade, capacidade, equipamento, segurança clínica, volume, duração, recuperação e combinações OPT. |
| AiPersonalizationController | Restringe a experiência a especialistas autenticados e a desenvolvimento ou testes. Na consulta ligada ao histórico, verifica também a atribuição, a execução clínica e a versão do plano antes e depois. |

As posições de potência nas combinações OPT ficam fixas porque requerem observação da variante. Na integração com a Fase 5, todas as posições ficam fixas. A IA apenas escolhe mensagens e o backend explica as decisões persistidas ou calculadas. Não há migrações, persistência de planos ou publicação neste percurso. Uma futura integração de escrita deve repetir a verificação de elegibilidade e revisão dentro da transacção que efectivamente publicar o plano.

## Contrato JSON do fornecedor

Versão de contrato e prompt proact-ai-personalization-v1. O utilizador selecciona um estilo fechado. A preferência por exercício é representada por um booleano de catálogo, sem texto livre. O envio é limitado a 12 posições e 6 500 bytes de JSON. Os exemplos abaixo são sintéticos.

```json
{
  "version": "proact-ai-personalization-v1",
  "goal": "GENERAL_FITNESS",
  "style": "ENCOURAGING",
  "sessions": 2,
  "explain": true,
  "slots": [
    {
      "slot": 0,
      "role": "CONTROL",
      "currentId": 7001,
      "choices": [
        {"exerciseId": 7001, "patterns": ["SQUAT"], "preferred": false},
        {"exerciseId": 7002, "patterns": ["SQUAT"], "preferred": true}
      ]
    }
  ]
}
```

```json
{
  "version": "proact-ai-personalization-v1",
  "rankings": [{"slot": 0, "orderedIds": [7002, 7001]}],
  "messages": [
    {"session": 0, "message": "CONTROL"},
    {"session": 1, "message": "SESSION_PURPOSE"}
  ]
}
```

O JSON do fornecedor usa índices locais e ignorados fora do pedido. Deve devolver exactamente os IDs de cada posição, em ordem de preferência, e uma mensagem por sessão quando solicitada. Os códigos possíveis são CONTROL, CONSISTENCY e SESSION_PURPOSE. O código Java converte-os em texto em português. Relatórios, identidade do praticante, IDs de plano, histórico, condições, credenciais, nomes do catálogo e texto de preferências não entram no pedido externo. Campos extra, campos repetidos, tipos coercivos, índices desconhecidos, IDs novos e texto livre resultam em fallback ou rejeição. A separação da capacidade de executar acções e a validação de saída seguem as recomendações de segurança da OWASP. [OWASP Prompt Injection Prevention](https://cheatsheetseries.owasp.org/cheatsheets/LLM_Prompt_Injection_Prevention_Cheat_Sheet.html)

## Falhas, custos e auditoria

A aplicação devolve a referência após nova validação se houver erro de comunicação, resposta inválida, uso excessivo, timeout ou substituição incompatível. Se a referência entretanto perdeu validade, gera outra prescrição determinística ou devolve insuficiência. No percurso de progressão com prescrição congelada, uma referência revogada exige nova avaliação. Nenhum plano sem referência válida motiva uma chamada ao fornecedor.

O limite total por pedido é 1 500 ms por omissão. Existe um trabalhador com fila de tamanho um. Um erro de transporte transitório admite uma segunda tentativa dentro do mesmo prazo. Os limites diários são partilhados entre instâncias por PostgreSQL, com reservas por conta e globais no dia UTC. A reserva conservadora usa bytes de entrada, a margem do protocolo e o tecto de saída de 700 tokens. O fornecedor pode ter os seus próprios limites e políticas de transporte. As reservas persistem após reinício. Os preços são opcionais e, quando configurados, calculam um custo estimado a partir dos tokens comunicados pelo fornecedor.

Os logs observam versões do prompt, motor e OPT, revisões do catálogo, resultados de substituição, razões, fallback, tentativas, latência, modelo, tokens e custo estimado. Os corpos e o contexto do utilizador ficam fora dos logs desta fase. Se o fornecedor não devolver tokens ou preços efectivos, o custo fica sem valor.

O controlador exige o perfil dev ou test, sem prod nem production, e training.ai-personalization.preview=true. O fornecedor exige adicionalmente training.ai-personalization.provider-enabled=true. As definições timeout-ms, max-output-tokens, max-calls-per-day, max-tokens-per-day, model, input-usd-per-million e output-usd-per-million partilham esse prefixo. A integração de histórico exige ainda training.progression.preview=true. As [cinco pendências de segurança](training-production-security-backlog.md) continuam abertas.

## Comparação sintética

O mesmo perfil e a mesma semana de estabilização usam duas sessões de 20 minutos, com as mesmas séries, repetições, cadência e descanso.

| Cenário | Resultado |
|---|---|
| Referência Java | O ID sintético 7001 mantém-se nas duas sessões. |
| Personalização válida | O ID sintético 7002 substitui a primeira ocorrência de 7001. O tempo e a dose mantêm-se. |
| Alternativa unilateral excede tempo | A proposta é rejeitada e mantém-se 7001. |
| Alternativa revogada durante a chamada | A validação rejeita a proposta e restitui a referência se continuar válida. |
| Progressão e recuperação | A prescrição e as decisões previamente calculadas mantêm-se. Apenas as explicações podem ser personalizadas. |

A resposta simulada válida reporta 11 tokens de entrada e 7 de saída. Com tarifas sintéticas de USD 1 por milhão em ambos os sentidos, o teste verifica USD 0,000018. Estes números validam o cálculo e não estimam preços ou latência de produção.
