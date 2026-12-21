# Experiências de 15 dias no ProAct

## Candidato de integração

- Frontend feat/module-help-dev, commits f7432f76 e 8cbdf912. O perfil apresenta a validade e volta à empresa do checkout. Manual d3fa3337242c, versão anterior 9ad739adf814. Manter separados os manuais de administração.
- Billing develop, commit 65e9153. Registos release/catalogo-379, alteração de segurança e migração de expiração no mesmo commit deste documento.
- Compilar a partir dos commits limpos. Não incluir alterações locais de treino, credenciais, perfis de teste, dumps ou ficheiros de outras cópias de trabalho.

## Históricos Flyway

| Destino | Histórico observado | Ação |
| --- | --- | --- |
| DEV isolado | trialdev com V24–V30 e V36. A variante trial_full_check validou 37 entradas, incluindo treino e catálogo | Não copiar o histórico para outros destinos |
| DEV partilhado | registos, antes V23.1. Aplicadas V29, V30 e V36 de expiração depois do ensaio em trialcurrent. 23 entradas validadas | Incluir os quatro scripts legacy apenas quando já constarem no histórico com os mesmos checksums. As versões intermédias ausentes ficam fora desta entrega |
| Horas | Os registos locais de produção mostram V36 de treino. O ensaio de distribuição reserva V37–V39 para Horas | Confirmar diretamente os dois históricos antes de numerar a migração de expiração. Nunca sobrepor V36 ou V37 |

O checksum de V29 é -49735860 e o de V30 é -804869884. A V36 de expiração tem checksum 2096510569. A V36 de treino tem checksum -110936311. A numeração do candidato de catálogo só vale para essa linhagem.

## Condições para avançar

1. Obter com acesso só de leitura o histórico atual de produção. Conferir public.flyway_schema_history e proact_release.flyway_schema_history no destino Horas e registos.flyway_schema_history quando existir. Comparar versão, script, checksum e sucesso. Parar se houver divergências. Não usar repair, clean ou edição do histórico.
2. Verificar se registos.expired_module_trials e a coluna fiscal_granted de registos.dashboard_trial_companies já existem. Se faltarem, preparar uma migração aditiva com a próxima versão livre na linhagem correta e ensaiar o conjunto exato num restauro isolado. Se V39 for a última e V40 estiver livre, avaliar V40. Não empacotar migrações concorrentes.
3. Guardar imagens por digest, configuração efetiva, permissões e histórico. Efetuar backup PostgreSQL consistente em formato custom, cifrado, com SHA-256 e retenção conforme o destino. Confirmar restauro separado e recuperação até ao instante anterior. Comparar dados por âmbito, utilizador, empresa e plano, incluindo titulares, datas, ofertas, membros, subscrições, pagamentos e recibos. Não exportar dados pessoais para relatórios.
4. Verificar acessos com os papéis reais de execução. O script permissions-dev.sql está limitado à base DEV e à sua cópia. Nunca o aplicar em produção. Billing precisa de leitura e inserção de experiências, sem atualização ou eliminação. Registos precisa de leitura das vistas de acesso.
5. Validar o diferencial de acesso por empresa antes de ativar FATURAS_SUBSCRICOES_ENABLED=true. Manter subscricao_exigida=false nas empresas isentas. Confirmar 200 para subscrições válidas, isenções e ofertas, e 403 para experiências expiradas sem outro direito. Bloquear se um cliente legítimo perder acesso. Não ativar no serviço antigo de Horas sem suporte fiscal.
6. Confirmar STRIPE_DASHBOARDS_ENABLED=true, preços, origens HTTPS, configuração VAPID e destinos por ambiente. Testar entrega direta a um endpoint HTTPS de homologação e o regresso a /perfil?painel=planos com a empresa correta. Os segredos do Stripe CLI são exclusivos de DEV. Nunca usar chaves Sandbox em produção.

## Publicação sujeita a autorização própria

Aplicar apenas as alterações aditivas ensaiadas. Validar permissões e vistas antes de atualizar Billing e Registos. Verificar saúde, erros e autenticação. Ativar a política fiscal no serviço compatível após conferir as isenções. Publicar o frontend e os manuais correspondentes por último. Confirmar no iPhone e no iPad reais antes de ampliar a disponibilização.

## Reversão e monitorização

- Se houver perda de acesso legítimo, acesso após expiração, duplicação, divergência de datas, falha de assinatura ou aumento sustentado de erros, suspender novas ativações no gateway e interromper a expansão. Conservar receção de webhooks, registos e identificadores de idempotência.
- Repor frontend e serviços compatíveis pelos digests anteriores. Manter tabelas, vistas e histórico. Não desativar globalmente a proteção fiscal para resolver um caso individual. Não invalidar todo o Redis.
- Em caso de corrupção, restaurar em separado, reconciliar alterações e eventos posteriores ao backup e obter autorização antes da troca. Não repor dados sintéticos em produção.
- Vigiar durante a publicação, após 15 e 60 minutos e às 24 horas. Comparar ativações por âmbito, conflitos, 401/403/5xx, tempos e falhas dos webhooks, recibos duplicados, checkouts pendentes, acessos indevidos e empresas com direitos divergentes. Voltar a verificar a expiração ao 15.º dia. Não registar tokens, corpos Stripe ou dados pessoais.
