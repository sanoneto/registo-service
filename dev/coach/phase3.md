# Simulação híbrida DEV

Usar apenas uma base descartável com dev/coach/setup.sql. O registo coach_sim
é exclusivo do Coach, separado de Training e Nutrition. Não reutilizar uma base
de testes entre execuções. Não aplicar em produção.

No perfil dev, coach.sim.enabled exige true. Definir coach.sim.until como instante UTC
de expiração, coach.sim.monthly-micros como teto global fictício (0 por omissão,
máximo 5 000 000) e coach.sim.premium-accounts como lista separada por vírgulas
de SHA-256 hex minúsculo de COACH_SIM/ seguido da identidade autorizada em UTF-8.
Lista vazia por omissão. Não colocar identidades ou hashes no Git.

Só SUMMARY pode reservar. Limites por conta em UTC de 5/dia, 90/mês, um pedido
ativo e 112 500 microdólares simulados/mês. Reserva de 1 250 antes da simulação,
com reconciliação pelo custo sintético arredondado para cima. Entrada até 2 000
unidades e saída até 500. O simulador recebe apenas intenção e quantidade.
Falha incerta preserva a reserva, sem repetição. Um HELD não reconciliado bloqueia
novas simulações da conta até revisão. Não há faturação, chaves ou fornecedor remoto.

Para CoachHybridIT usar COACH_TEST_DB no formato jdbc:postgresql://127.0.0.1:PORTA/coach_test,
utilizador dev e COACH_TEST_PASSWORD numa instância nova de PostgreSQL 17.
