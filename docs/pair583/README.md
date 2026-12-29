# Candidato DEV 48.1 — consulta histórica

Base 547a421 + 6fccd47. Interface c433d0b + dcf2ce4d. A correção da sessão pode ser entregue antes do par, primeiro serviço e depois interface. Pendente de validação autenticada integrada.

Ensaio em PostgreSQL isolado, backup SHA-256 7D6A8BC6614DBC254AEB75DBC473394B791C077D05F7988C1EECDAB3EB762127. before.sql e after.sql exclusivamente no clone descartável com versão sintética. Flyway 11.7.2 sobre 48, checksum 153725437. Segunda execução sem migrações. 22 planos, 13 históricos, uma aprovação e nenhum direito na amostra. Uma referência PUSH alterada. Reversão sem diferenças nos dados comparados.

Antes da entrega confirmar versão 48 e ausência de migrações posteriores, obter e restaurar novo backup e confirmar SHA do vídeo 583, revisão e identidade. Suspender escrita durante migração, validar lista, reprodução, isolamento e sessões antes de reabrir. Publicar interface apenas após backend saudável. Não distribuir a V49 global. Reconciliar a normalização com 801 IDs, excluindo o alias 733 da seleção e preservando o diário e a identidade 583. Se já aplicada uma versão superior, parar e preparar nova versão ordenada.

Reverter primeiro a interface. Conservar cópia restrita do diário. reverse.sql é ensaio de dados com controlo de divergência. Em ambiente gerido adaptar a nova migração compensatória sem BEGIN/COMMIT externos, apenas sem novos vínculos ou alterações, mantendo a cadeia Flyway. Em caso de divergência parar e reconciliar. Nunca repor backup sobre transações novas.

Consulta pelo especialista sem consultar a sessão pessoal do cliente. O vídeo de um registo antigo sem ID exige o nome e a referência certificada. Sem correspondência inequívoca fica indisponível. Sem comandos novos. Revisão final do manual e PDF pendente.
