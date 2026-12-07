# Especificação de Testes de Sistema (E2E — Trabalho 2): Importação CSV / `TransactionRowMapper`

**Disciplina:** Qualidade de Software (COS482) — UFRJ 2026.2  
**Autor:** Arthur Monteiro Senra  
**Funcionalidade sob teste:** Importação de transações de investimento via CSV (`ImportTransactionsModal` → `TransactionImportController` → `TransactionImportService` → `TransactionRowMapper` → `HoldingComputeService` → PostgreSQL 16).  
**Suíte automatizada:** [`frontend/e2e-system/csv-transaction-import.spec.ts`](../../frontend/e2e-system/csv-transaction-import.spec.ts)  
**Configuração:** [`frontend/playwright.system.config.ts`](../../frontend/playwright.system.config.ts) e [`frontend/e2e-system/auth.setup.ts`](../../frontend/e2e-system/auth.setup.ts)  


---

## 1. Por que Playwright e não Selenium?

A escolha pelo **Playwright (`@playwright/test` 1.60.0)** no lugar do Selenium baseou-se em cinco razões técnicas e arquiteturais:

| Critério | Playwright (escolhido) | Selenium WebDriver |
|---|---|---|
| **Integração nativa com o projeto Picsou** | Já é dependência oficial do repositório (`frontend/package.json`) e já possui a configuração de testes de sistema (`playwright.system.config.ts`) e autenticação compartilhada (`auth.setup.ts`) usadas pelo grupo. | Exigiria adicionar novas dependências (bindings + WebDriver), duplicando infraestrutura de testes no repositório. |
| **Espera automática (*auto-waiting*)** | Aguarda automaticamente elementos ficarem visíveis, estáveis e habilitados antes de clicar ou preencher, eliminando `sleep` explícitos e reduzindo testes intermitentes (*flaky*) em telas React assíncronas (TanStack Query + modais Radix UI). | Exige `WebDriverWait` / `ExpectedConditions` verbosos em quase toda interação assíncrona. |
| **Inspeção nativa de rede e API (`waitForResponse` + `page.request`)** | Permite capturar e validar **no mesmo teste** o cabeçalho `Content-Type: multipart/form-data`, o payload JSON enviado (`feesIncludedInAmount`), o status HTTP (`200`/`201`) e consultar `GET /api/accounts/{id}/transactions` autenticado com os mesmos cookies da sessão. | Não oferece interceptação/inspeção de rede nem cliente HTTP autenticado integrados de forma nativa (depende de proxies ou CDP manual). |
| **Reuso de sessão (`storageState`) contra rate limiting** | O projeto `setup` (`auth.setup.ts`) faz login **uma única vez** e salva cookies + `localStorage` em disco, respeitando o limite real do backend (5 logins a cada 15 min no Bucket4j). | Exigiria gerenciamento manual de cookies/storage entre sessões de WebDriver. |
| **Evidências e diagnóstico integrados** | Gera relatório HTML navegável, screenshots anexados passo a passo (`registrar()`) e *traces* em caso de falha sem bibliotecas externas. | Requer configuração manual de captura de telas e integrações adicionais de relatório. |

---

## 2. Requisitos Funcionais Abordados (Fontes no Repositório)

O projeto Picsou não mantém um documento SRS único; os requisitos funcionais ficam documentados por módulo em `docs/features/`. Para o escopo da importação CSV e de `TransactionRowMapper`, os requisitos foram extraídos das seguintes especificações oficiais do repositório:

- [`docs/features/csv-transaction-import.md`](../../docs/features/csv-transaction-import.md) *(Issue #38 — especificação principal do importador CSV de transações)*;
- [`docs/features/manual-transactions.md`](../../docs/features/manual-transactions.md) *(regras de sinal BUY/SELL e inclusão de taxas no PMP / cost basis)*;
- [`docs/features/ISIN_TO_TICKER_CONVERSION.md`](../../docs/features/ISIN_TO_TICKER_CONVERSION.md) *(normalização de ticker/ISIN)*;
- [`entrega_arthur/testes_manuais/especificacao_testes_manuais.md`](../testes_manuais/especificacao_testes_manuais.md) *(casos manuais `TC-01` a `TC-05` do TestLink da Entrega 1)*.

### Detalhamento dos Requisitos Funcionais Testados em Nível de Sistema

| ID | Requisito Funcional | Origem na Especificação | Como é Verificado no Teste de Sistema (E2E) |
|---|---|---|---|
| **RF-01** | **Importação CSV em 2 fases exclusiva para contas manuais de investimento:** apenas contas `PEA`, `COMPTE_TITRES` e `CRYPTO` manuais oferecem importação CSV em duas etapas (*Preview* com detecção de dialeto/colunas → *Execute* com confirmação do usuário), gravando transações com `is_manual = true` e recalculando posições (*holdings*). | `csv-transaction-import.md` (*How it works*, *Gotchas*) | **E2E-01** percorre os 3 passos do modal numa conta `PEA` manual e confirma transações + holdings na página da conta; **E2E-06** confirma que uma conta `CHECKING` não exibe o botão `Importer CSV`. |
| **RF-02** | **Inferência do tipo de operação (`BUY`/`SELL`):** quando a coluna de lado (`side`) está vazia ou omitida, o sistema infere a operação a partir do sinal do montante total (`amount < 0` → `BUY`; `amount ≥ 0` → `SELL`). | `csv-transaction-import.md` + `TransactionRowMapper` + `TC-03` | **E2E-03** envia CSV com coluna `Side` vazia/em branco e montantes `-1500.00`, `2000.00` e `-380.00`, validando no backend `txType = BUY`, `SELL` e `BUY`. |
| **RF-03** | **Validação de integridade de campos obrigatórios:** linhas com quantidade ausente, igual a zero ou negativa devem ser rejeitadas com mensagem amigável (`"Missing or non-positive quantity"`). | `csv-transaction-import.md` + `TransactionRowMapper` + `TC-02` | **E2E-02** envia CSV com quantidades `0`, `-5` e vazia, validando a rejeição de todas as 3 linhas com a mensagem exata na interface e nenhuma gravação no banco. |
| **RF-04** | **Derivação de preço unitário com ajuste de taxas embutidas:** quando `unitPrice` está ausente e o usuário marca `"Les frais sont déjà inclus dans le montant"` (`feesIncludedInAmount = true`), o preço unitário é recuperado por `(\|amount\| - fees) / qty` em `BUY` e `(\|amount\| + fees) / qty` em `SELL`. | `csv-transaction-import.md` + `TransactionRowMapper` + `TC-04` | **E2E-04** marca o checkbox no passo 2 do assistente, valida `feesIncludedInAmount: true` no payload JSON enviado e confirma `pricePerUnit = 10` em `BUY` (`-105`, taxa `5`) e `SELL` (`95`, taxa `5`). |
| **RF-05** | **Herança de moeda nativa da conta:** quando a coluna de moeda do CSV está vazia ou só contém espaços, a transação herda a moeda configurada na conta-alvo (`account.currency`). | `TransactionRowMapper` + `TC-05` | **E2E-05** envia CSV com coluna `Currency` vazia/em branco numa conta `PEA` em `EUR` e valida `nativeCurrency = "EUR"` nas transações persistidas. |
| **RF-06** | **Resolução e persistência de ticker/nome do ativo:** os campos `ticker`, `name` e `description` resolvidos pelo `InstrumentFieldResolver` são persistidos nas transações e refletidos na tabela de posições (*holdings*). | `csv-transaction-import.md` + `ISIN_TO_TICKER_CONVERSION.md` | **E2E-01** valida exibição de `Apple Inc.` e `AAPL` na interface da conta após importação e confirma os campos persistidos na API. |
| **RF-07** | **Convenção única de sinal do montante assinado com taxas:** `BUY = -(qty × price + fees)` e `SELL = +(qty × price - fees)`, mantida consistente entre entrada manual e importação CSV. | `csv-transaction-import.md` + `manual-transactions.md` (`TransactionAmountCalculator`) | **E2E-01** valida `amount = -1505` (`BUY`) e `2097.5` (`SELL`); **E2E-04** valida `amount = -105` (`BUY`) e `95` (`SELL`). |
| **RF-08** | **Tolerância e relato de erros por linha:** falhas de validação em linhas individuais não derrubam o assistente nem retornam erro 500; o resultado lista `imported`, `skipped` e cada erro com número da linha 1-based (`Ligne N: ...`). | `csv-transaction-import.md` (*Technical choices*: tolerant per-row errors) | **E2E-02** valida status HTTP **201**, `imported: 0`, `skipped: 3` e exibição das linhas `Ligne 2`, `Ligne 3` e `Ligne 4` no modal de resultado. |

---

## 3. Arquitetura do Ambiente de Sistema e Decisões

```text
Chromium (Playwright) ──► Vite HTTPS (:5173, proxy /api) ──► Spring Boot (:8080, profile dev) ──► PostgreSQL 16 (Docker, Flyway)
```

- **Sem modo demo:** diferentemente de `frontend/e2e/` (`playwright.config.ts`), que intercepta `/api/*` no navegador, a suíte `frontend/e2e-system/` (`playwright.system.config.ts`) executa contra o frontend real, o backend Spring Boot real e um banco PostgreSQL 16 real.
- **Repetibilidade e isolamento de dados:** cada caso de teste cria sua própria conta (`E2E PEA TC01`..`TC05` ou `E2E Conta Corrente`) via `POST /api/accounts` autenticado e remove todas as contas criadas no `afterEach` (`DELETE /api/accounts/{id}`).
- **Respeito integral aos limites de segurança (Bucket4j):**
  - *Login (5 tentativas / 15 min):* resolvido pelo projeto `setup` (`auth.setup.ts`), que autentica **1 única vez** e compartilha o estado de sessão (`storageState`) com os 6 testes.
  - *Importação (`syncBuckets`: 10 requisições / min por IP):* os cenários `E2E-01` a `E2E-05` consomem exatamente 2 requisições cada (`preview` + `import` = 10), e `E2E-06` verifica a ausência do botão `Importer CSV` na interface da conta `CHECKING` (0 requisições de importação), totalizando **10 requisições** — respeitando o rate limit real sem contorná-lo.
- **Fixtures dedicados em `frontend/e2e-system/fixtures/`:**
  - `csv_tc01_caminho_feliz.csv`
  - `csv_tc02_quantidade_invalida.csv`
  - `csv_tc03_deducao_operacao.csv`
  - `csv_tc04_preco_com_taxas.csv`
  - `csv_tc05_moeda_heranca.csv` *(corrigido o caractere `;` na linha 2 do CSV manual original para `,` para manter integridade das 9 colunas)*

---

## 4. Catálogo dos Casos de Teste de Sistema (`csv-transaction-import.spec.ts`)

| ID | Caso Manual / Requisitos | Passos Executados no Navegador | Asserções (UI + Rede + Persistência) | Prints |
|---|---|---|---|---|
| **Setup** | Autenticação (`auth.setup.ts`) | Abre `/login`, preenche `#username` e `#password`, clica em `Se connecter` e salva `storageState`. | Redirecionamento fora de `/login`; sessão reutilizada pelos 6 testes. | — |
| **E2E-01** | **TC-01** · `RF-01`, `RF-03`, `RF-06`, `RF-07` | Abre `/accounts/{id}` → clica `Importer CSV` → upload de `csv_tc01_caminho_feliz.csv` → revisa mapeamento (`Aperçu (2 lignes)`) → clica `Importer` → clica `Terminé`. | `/preview` retorna **200** (`multipart/form-data`); `/import` retorna **201** (`imported: 2, skipped: 0`); exibe `2 transactions importées`, `Apple Inc.` e `AAPL` na conta; API confirma `AAPL` (`BUY`, `-1505`, `USD`, `isManual: true`) e `MSFT` (`SELL`, `2097.5`, `USD`). | `e2e_01` a `e2e_04` |
| **E2E-02** | **TC-02** · `RF-03`, `RF-08` | Abre modal → upload de `csv_tc02_quantidade_invalida.csv` (qty `0`, `-5` e vazia) → clica `Importer`. | `/import` retorna **201** (`imported: 0, skipped: 3`); modal exibe `0 transactions importées`, `3 lignes ignorées` e `Ligne 2/3/4: Missing or non-positive quantity`; 0 transações persistidas. | `e2e_05` |
| **E2E-03** | **TC-03** · `RF-02` | Abre modal → upload de `csv_tc03_deducao_operacao.csv` (`Side` vazio, amounts `-1500`, `2000`, `-380`) → clica `Importer`. | `/import` retorna **201** (`imported: 3, skipped: 0`); exibe `3 transactions importées`; API confirma `AAPL = BUY`, `MSFT = SELL`, `AMZN = BUY`. | `e2e_06` |
| **E2E-04** | **TC-04** · `RF-04`, `RF-07` | Abre modal → upload de `csv_tc04_preco_com_taxas.csv` (sem `UnitPrice`) → marca checkbox `Les frais sont déjà inclus dans le montant` → clica `Importer`. | Payload JSON contém `feesIncludedInAmount: true`; `/import` retorna **201** (`imported: 2`); API confirma `AAPL` (`pricePerUnit = 10`, `amount = -105`) e `MSFT` (`pricePerUnit = 10`, `amount = 95`). | `e2e_07` |
| **E2E-05** | **TC-05** · `RF-05` | Abre modal na conta `PEA` (`EUR`) → upload de `csv_tc05_moeda_heranca.csv` (`Currency` vazia/espaços) → clica `Importer`. | `/import` retorna **201** (`imported: 2, skipped: 0`); exibe `2 transactions importées`; API confirma `nativeCurrency = "EUR"` nas 2 transações. | `e2e_08` |
| **E2E-06** | `RF-01` (elegibilidade de conta) | Cria conta `CHECKING` (`E2E Conta Corrente`) e navega para `/accounts/{id}`. | Conta renderizada na tela e botão `Importer CSV` ausente (`count = 0`). | `e2e_09` |

---

## 5. Como Executar

```bash
# 1. Subir PostgreSQL 16 local (ou usar a instância do docker compose)
docker run -d --name picsou-e2e-pg \
  -e POSTGRES_DB=picsou -e POSTGRES_USER=picsou -e POSTGRES_PASSWORD=picsou \
  -p 5432:5432 postgres:16-alpine

# 2. Subir o backend Spring Boot (profile dev, porta 8080)
cd backend
JWT_SECRET=<segredo-com-ao-menos-32-caracteres> \
  mvn spring-boot:run -Dspring-boot.run.profiles=dev

# 3. Subir o frontend Vite (HTTPS em https://localhost:5173, proxy /api -> :8080)
cd frontend
npm install
npm run dev

# 4. Instalar Chromium (uma única vez) e executar a suíte de sistema
npx playwright install chromium
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> \
  npx playwright test -c playwright.system.config.ts e2e-system/csv-transaction-import.spec.ts

# Abrir relatório HTML do Playwright:
npx playwright show-report playwright-report-system
```

---

## 6. Resultados da Execução e Evidências (Prints)

Execução realizada em **06/12/2026** contra a aplicação real (Chromium 159 / Playwright 1.60.0 → Vite 7 → Spring Boot 3.4.9 → PostgreSQL 16). Resultado: **7 / 7 passando em 29,4 s** (`1 setup + 6 cenários E2E`). Log completo em [`log_terminal_sistema_trab2.txt`](log_terminal_sistema_trab2.txt).

| # | Teste | Tempo | Status |
|---|---|:---:|:---:|
| 1 | `[setup] auth.setup.ts › login` | 4,0 s | **Passou** |
| 2 | `E2E-01 (TC-01): importa CSV completo com BUY e SELL e atualiza transações e posições` | 6,2 s | **Passou** |
| 3 | `E2E-02 (TC-02): rejeita quantidades zero, negativa e vazia exibindo erro por linha` | 2,8 s | **Passou** |
| 4 | `E2E-03 (TC-03): deduz BUY/SELL pelo sinal do montante quando Side está vazio` | 2,5 s | **Passou** |
| 5 | `E2E-04 (TC-04): calcula preço unitário reverso quando taxas estão embutidas no montante` | 2,5 s | **Passou** |
| 6 | `E2E-05 (TC-05): herda moeda da conta (EUR) quando coluna Currency está vazia` | 2,3 s | **Passou** |
| 7 | `E2E-06 (RF-01): conta corrente (CHECKING) não exibe o botão Importer CSV` | 2,0 s | **Passou** |

### Prints Capturados Automaticamente pelo Playwright (`prints/`)

| # | Print | O que comprova |
|---|---|---|
| 1 | [`e2e_01_passo1_upload.png`](prints/e2e_01_passo1_upload.png) | Passo 1 do modal `Importer des transactions depuis un CSV` aberto na conta `E2E PEA TC01`. |
| 2 | [`e2e_02_passo2_mapeamento.png`](prints/e2e_02_passo2_mapeamento.png) | Passo 2 com dialeto detectado (`,`, `1.23`, `yyyy-MM-dd`), colunas mapeadas e tabela `Aperçu (2 lignes)`. |
| 3 | [`e2e_03_passo3_resultado.png`](prints/e2e_03_passo3_resultado.png) | Passo 3 confirmando `2 transactions importées`. |
| 4 | [`e2e_04_conta_com_transacoes_e_holdings.png`](prints/e2e_04_conta_com_transacoes_e_holdings.png) | Página `/accounts/{id}` atualizada com as transações manuais importadas e a posição `AAPL` em Holdings. |
| 5 | [`e2e_05_tc02_erros_quantidade.png`](prints/e2e_05_tc02_erros_quantidade.png) | `TC-02`: `0 transactions importées`, `3 lignes ignorées` e erros detalhados para `Ligne 2`, `Ligne 3` e `Ligne 4`. |
| 6 | [`e2e_06_tc03_deducao_side.png`](prints/e2e_06_tc03_deducao_side.png) | `TC-03`: conclusão da importação de 3 transações com `Side` inferido pelo sinal do montante. |
| 7 | [`e2e_07_tc04_checkbox_taxas_embutidas.png`](prints/e2e_07_tc04_checkbox_taxas_embutidas.png) | `TC-04`: passo 2 com checkbox `Les frais sont déjà inclus dans le montant` marcado e `UnitPrice` vazio. |
| 8 | [`e2e_08_tc05_moeda_herdada.png`](prints/e2e_08_tc05_moeda_herdada.png) | `TC-05`: conclusão da importação de 2 transações herdando a moeda `EUR` da conta. |
| 9 | [`e2e_09_conta_checking_sem_import_csv.png`](prints/e2e_09_conta_checking_sem_import_csv.png) | `E2E-06`: detalhe da conta `E2E Conta Corrente` (`CHECKING`) sem o botão `Importer CSV`. |

![E2E-01 — Passo 2: Mapeamento de Colunas](prints/e2e_02_passo2_mapeamento.png)

![E2E-01 — Conta atualizada com Transações e Holdings](prints/e2e_04_conta_com_transacoes_e_holdings.png)

![E2E-02 — Erros de Validação por Linha (TC-02)](prints/e2e_05_tc02_erros_quantidade.png)
