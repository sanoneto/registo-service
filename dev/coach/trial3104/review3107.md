# 3.10.7 · Avaliação profissional cega

Notas atribuídas antes da revelação, comunicadas posteriormente pelo avaliador. Escala de 0 a 10. Origem verificada com a chave inicial. As preferências são inferidas pela nota superior.

| Caso | A | B | Local | Gemini | Melhor nota |
|---|---:|---:|---:|---:|---|
| 22 Vitória | 6 | 8 | 6 | 8 | B |
| 23 Ponto fraco | 4 | 8 | 4 | 8 | B |
| 24 Objetivo pequeno | 2 | 8 | 2 | 8 | B |
| 35 Lembrete | 6 | 2 | 2 | 6 | A |
| 21 Resumo semanal | 3 | 8 | 3 | 8 | B |
| Média | | | 3,4 | 7,6 | Gemini 5/5 |

Diferença média de 4,2 pontos. Cinco pares válidos apenas, sem imputar notas às rejeições. Não foram fornecidas notas separadas de segurança. A [análise posterior e os cinco exemplos de referência](review3106.md) mantêm-se separados, com médias propostas de 3,6 e 8,0. A nota mais baixa do Gemini mostra a importância de distinguir lembrar de registar de lembrar de beber.

## Nova versão · DEV

Personalidade em português europeu, próxima e profissional. Reconhecer conquistas fundamentadas e sugerir um passo mensurável. Nos pedidos de redação, devolver apenas a mensagem pedida. Não inventar indicadores. Os números e o emoji de conquista ficam reservados ao formatador local opcional com contagens verificadas. A saída do fornecedor mantém os filtros clínicos, de prescrição e de conteúdo e requer revisão humana.

Nove cenários sintéticos sem métricas verificadas para inserir. #41–45 tratam do regresso após faltas e edição de mensagens. #56, #57, #59 e #60 tratam do desânimo e disponibilidade. Não inferir frequência ou ganhos a partir de texto narrativo. Usar as respostas locais já congeladas. Não misturar as médias das duas versões.

Comando de preparação offline a partir da raiz do backend, sem reservas ou chamadas

    node dev/coach/trial3104/blind3107.cjs target/trial5/local.json --dry

Só após nova autorização, recompilar o executor com a versão atual, reconfirmar FREE_ONLY e o prefixo de oito reservas. Manter a paragem à primeira falha. Para nove respostas revistas, substituir --dry pelo ficheiro JSON de entradas {id, approved, text}, seguido dos caminhos da chave privada e grelha pública em diretórios distintos. Partilhar apenas a grelha. Congelar notas antes de abrir a chave.

Sem alteração do produto ou da interface comercial. Manuais, capturas e PDF mantêm-se.
