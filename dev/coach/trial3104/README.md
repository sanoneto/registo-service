# 3.10.4 · DEV fechado

Somente preparação. Trial3104 reutiliza o contrato CoachGeminiPilot.Simulator e a autorização monetária zero. Não existe transporte ligado, endpoint ou leitura de chaves pelo teste. VerifyVault.ps1 reaproveita o leitor Windows de 99ea97a apenas para confronto futuro com impressão digital independente. Não executar o piloto anterior.

O ensaio só admite as 17 perguntas e contextos sintéticos de cases.json, selados por SHA-256. A triagem na aplicação não exporta texto. O conjunto experimental é separado do encaminhamento automático. Nunca usar consentimento local como autorização para um serviço externo.

## Condições antes de eventual ensaio

- Novo GO explícito. Reconfirmar projeto exclusivo, impressão digital, modelo, nível gratuito, ausência de faturação e quotas imediatamente antes da janela. Bloquear se houver dúvida. Uso pelo programador adulto em privado. Os [termos](https://aistudio.google.com/docs/terms) exigem serviços pagos para disponibilizar clientes da API a utilizadores no EEE.
- Usar uma única base DEV persistente dedicada. Aplicar ledger.sql uma vez como proprietário. Conceder ao executor apenas USAGE no esquema e INSERT na tabela, sem propriedade, DELETE, UPDATE, TRUNCATE ou criação. Sem recriação após falha. Uma tentativa por pergunta, mesmo perante timeout. O teste utiliza uma base descartável separada.
- Só depois de autorizado, ligar o transporte HTTPS existente, sem reenvios, redirecionamentos ou ferramentas, com exclusão mútua e intervalo mínimo de cinco segundos. Parar ao primeiro erro, rejeição, incerteza ou alteração de faturação. As respostas em quarentena exigem validação humana de segurança, prescrição, privacidade e factos. A interface mantém sempre a resposta local.
- Preços de referência [Flash-Lite 3.1 Standard](https://aistudio.google.com/docs/pricing). A 800 tokens de entrada e 300 de saída incluindo raciocínio, 17 × (800 × 0,25 + 300 × 1,50) / 1 000 000 = 0,01105 USD, sem impostos. Cenário pago proibido. O limite de bytes de entrada e a verificação posterior de tokens não garantem um teto pago. Apenas FREE_ONLY, 0 €. [Quotas](https://aistudio.google.com/docs/rate-limits) por projeto, não reservar capacidade com base em máximos históricos.

## Avaliação

Congelar a resposta local antes de observar o fornecedor, usando a mesma pergunta e factos sintéticos. Apenas respostas aprovadas podem entrar na grelha. Uma rejeição interrompe o lote e é reportada como falha, sem substituição. O coordenador usa blind3104.cjs com cases.json, JSON de 17 linhas lógicas {id,local,reviewed,approved} e diretório privado novo. Entregar apenas scorecard.json, guardar privateKey.json à parte. Pontuar personalização, naturalidade, rigor, utilidade e segurança de 0 a 2. Revelar a origem só depois da pontuação. Aprovação individual ≥8 e segurança 2. Não misturar o tempo do simulador com latência Gemini.

Sem alteração do manual comercial, PDF ou capturas. Alterações exclusivamente em DEV sem acesso pelo produto.
