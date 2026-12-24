# Oito percursos para revisão em DEV

Ferramenta de validação local, fora da aplicação. Não publica nem aprova planos.
Em sim/aprovadas319, usar o classpath de testes Java 21 do registo-service e compilar ReviewEight.java com -proc:none. Executar com o package dos serviços de planos. O utilitário lê o único conjunto de p1-confirmada.json, os metadados de review30-input.json e apenas as linhas FULL de resultado.csv. A identidade e aprovação dos dados de entrada são pré-requisitos. Não reutilizar com candidatos simulados.

Executar node review.cjs a partir da mesma pasta com os oito ficheiros plan-N.json, o inventário hybrid_v2_dev.json e as fichas locais originais. O relatório estático percursos.html é privado. Não distribuir as fichas. Para conferir as revisões de vídeo, comparar o identificador e a impressão da referência atual com os registos do serviço. Uma revisão de conteúdo não prova licença.

As medições usam contextos de teste e o filtro de elegibilidade sobre um conjunto isolado. Não demonstram a disponibilidade do catálogo no serviço em execução, nem a aquisição através de Billing. A recuperação é parametrizada. As quatro semanas são propostas de revisão, sem evolução observada. Não ativar a geração comercial.

## Painel privado e preparação audiovisual

Em DEV, abrir http://127.0.0.1:41990/planos/revisao-exercicios como especialista e escolher «Rever os oito percursos e os vídeos». Consultar a fila audiovisual no índice. A consulta é de leitura. Manter as decisões profissionais no processo de revisão existente.

Para atualizar, exportar verified.json com os IDs cujo último parecer para a referência atual é CONTENT_VERIFIED e studio.json com os pares id e name do Studio DEV. Atualizar o inventário dos 25 IDs utilizados. Executar review.cjs e depois queue.cjs no diretório indicado. Este último usa a cópia local-pre8.mjs do servidor DEV para gerar with-plans.mjs com a rota protegida. Conservar o ficheiro gerado fora da pasta pública. Repor a cópia e o frontend anteriores para reverter.

fila-studio.csv é uma lista de trabalho. Só preparar o manifesto do Studio com ficheiros reais, identidade e variante reconciliadas, comprovativo de direitos, duração e SHA-256 verificados. Não importar a fila diretamente. Não usar os pareceres de conteúdo como licença.
