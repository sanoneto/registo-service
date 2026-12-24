# Oito percursos para revisão em DEV

Ferramenta de validação local, fora da aplicação. Não publica nem aprova planos.
Em sim/aprovadas319, usar o classpath de testes Java 21 do registo-service e compilar ReviewEight.java com -proc:none. Executar com o package dos serviços de planos. O utilitário lê o único conjunto de p1-confirmada.json, os metadados de review30-input.json e apenas as linhas FULL de resultado.csv. A identidade e aprovação dos dados de entrada são pré-requisitos. Não reutilizar com candidatos simulados.

Executar node review.cjs a partir da mesma pasta com os oito ficheiros plan-N.json, o inventário hybrid_v2_dev.json e as fichas locais originais. O relatório estático percursos.html é privado. Não distribuir as fichas. Para conferir as revisões de vídeo, comparar o identificador e a impressão da referência atual com os registos do serviço. Uma revisão de conteúdo não prova licença.

As medições usam contextos de teste e o filtro de elegibilidade sobre um conjunto isolado. Não demonstram a disponibilidade do catálogo no serviço em execução, nem a aquisição através de Billing. A recuperação é parametrizada. As quatro semanas são propostas de revisão, sem evolução observada. Não ativar a geração comercial.
