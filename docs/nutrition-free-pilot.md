# Registo · FREE_PILOT

Exclusivo de Nutrition, sem ativar nutrition.commercial.enabled em Billing ou Registo. Necessita de nutrition.diary.enabled, do pilot-admin e da validação desse administrador já existentes. Não ativar o perfil nutrition-sandbox. Preservar todos os segredos e serviços anteriores.

1. Verificar no host o digest, o ID exato autorizado do Registo, os pins incluindo rollback, a versão do frontend, a fila Coolify e o restauro isolado do backup prévio. Verificar que rc39 tem V54 e que V55 continua livre. Aplicar V55 por Flyway, incluindo no histórico a origem da V54 já instalada. Nunca executar clean ou repair. Validar o checksum. Aplicar apenas os privilégios explicitamente autorizados em nutrition-free-grants.sql.
2. Configurar nutrition.free-pilot.enabled=true, nutrition.free-pilot.approved-notice=nutrition-v1.1 após aprovação e nutrition.free-pilot.gemini-key em segredo do serviço, exclusivamente do projeto gen-lang-client-0280310221. Configurar input-eur-million e output-eur-million sob o mesmo prefixo como limites superiores incluindo IVA e câmbio. valid-until deve ser um instante ISO UTC validado para o tarifário. A expiração bloqueia análises. Não partilhar a chave nem a usar noutras aplicações.
3. Reservar 5000 microeuros antes da chamada, máximo estimado 4500. As reservas sobrevivem a falhas, atrasos e retiradas do consentimento. O limite de 15 EUR em 768 horas é mais conservador que o mês civil. Quota de 150 por mês de Lisboa. Confirmar custos externos anteriores e reconciliar o consumo no painel do projeto com reservas e custos estimados. Se houver divergência, suspender os convites e as análises. Eliminar detalhes técnicos e convites revogados aos 30 dias, comprovativos 12 meses após revogação (UTC). Verificar a execução por minuto e o aviso V1.1 antes de admitir participantes.
4. Apenas após saúde, rede, base e controlo de acesso, publicar a versão correspondente com VITE_NUTRITION_DIARY=true, VITE_NUTRITION_FREE_PILOT=true e VITE_NUTRITION_COMMERCIAL=false. Validar acesso e revogação em conta sintética. Observar saúde, erros, reservas e custos por 30 minutos sem chamadas pagas de teste.
5. Para reverter, desativar FREE_PILOT, repor frontend e imagem anteriores por digest, manter as tabelas e o histórico. Revalidar isolamento e saúde. Não apagar quotas para corrigir o orçamento.

O acesso a PostgreSQL usa JdbcClient para reserva agregada com bloqueio transacional PostgreSQL e inserção condicional. As entidades JPA existentes e o Billing não são modificados.

## Cópias antes de abrir o piloto

Após V55 e nutrition-free-grants.sql, instalar ops/nutrition-backup.sh em /opt/proactive-backup e criar /var/backups/proact/nutrition-30d (root, 0700, fora da rotação global). Instalar ops/nutrition-retention em /etc/cron.d/ (root, 0644). Confirmar execução por minuto e alerta de falha independente da tarefa diária.

Na tarefa existente com set -euo pipefail, manter db e enc, carregar o script com source e definir:

    db_input(){ docker exec -i -e PGOPTIONS="$PGOPTIONS" "$id" "$@"; }

Substituir apenas a exportação pg_dump para enc pg por:

    nutrition_backup_pair /var/backups/proact/nutrition-30d

Associar os dois ficheiros cifrados do mesmo snapshot por nome e SHA-256. Só promover após validar ambos. Exigir expiração aos 30 dias também em réplicas. Verificar cópias globais anteriores antes da abertura. Não as apagar. Para restaurar em isolamento, verificar hashes, decifrar e restaurar primeiro o global e depois os dados Nutrition correspondentes ainda válidos. Reconciliar revogações, eliminações, consumo e prazos antes de reabrir. Em reversão manter a segregação e a expiração. Ensaio sintético em ops/nutrition-backup-test.sh.
