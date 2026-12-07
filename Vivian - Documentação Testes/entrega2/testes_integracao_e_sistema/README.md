# Testes de integração e de sistema: `FinaryImportService` (Vivian Souza)

**Disciplina:** COS482, Trabalho 2 (UFRJ 2026.2)
**Funcionalidade sob teste:** importação de arquivo Finary (.xlsx), em duas fases: *preview* (`POST /api/finary/preview`) e *import* (`POST /api/finary/import`).

Este documento registra **o que** foi testado em cada nível, **como** e **por quê**: as decisões e as alternativas descartadas. Os testes unitários estão em [`testes_unitarios/`](../testes_unitarios/README.md) (Mockito e técnica funcional, Entrega 2) e em [`entrega1/testes_automatizados/`](../../entrega1/testes_automatizados/README.md) (caminhos básicos, Entrega 1).

---

## 1. Visão geral: o que cada nível isola

```
            Navegador ──► Frontend React ──► Spring MVC ──► FinaryImportService ──► FinaryPersistenceHelper ──► JPA/Hibernate ──► PostgreSQL
Unitário                                                    [   real   ]            mock                       mock               –
Integração (HTTP)                            [  real   ]    mock
Integração (serviço)                                        [   real   ]            [ real ]                   [ real ]           [ real (Testcontainers) ]
Sistema (E2E)       [ real ]     [  real   ]  [  real   ]    [   real   ]            [ real ]                   [ real ]           [ real ]
```

| Nível | Arquivo | Ferramenta | Casos |
|---|---|---|---|
| Integração, camada HTTP | [`backend/src/test/java/com/picsou/controller/FinaryImportControllerIT.java`](../../../backend/src/test/java/com/picsou/controller/FinaryImportControllerIT.java) | JUnit 5 + `@WebMvcTest` + MockMvc + Mockito | 8 |
| Integração, serviço + banco | [`backend/src/test/java/com/picsou/service/FinaryImportServiceIT.java`](../../../backend/src/test/java/com/picsou/service/FinaryImportServiceIT.java) | JUnit 5 + `@DataJpaTest` + Testcontainers (PostgreSQL 16) + Flyway + Apache POI | 9 métodos (11 casos) |
| Integração, rollback (mock que falha) | [`backend/src/test/java/com/picsou/service/FinaryImportRollbackIT.java`](../../../backend/src/test/java/com/picsou/service/FinaryImportRollbackIT.java) | Idem + `@MockitoBean` | 2 |
| Sistema (E2E), funcional e não funcional | [`frontend/e2e-system/finary-import.spec.ts`](../../../frontend/e2e-system/finary-import.spec.ts) | Playwright (Chromium) | 5 |
| Sistema (E2E), funcional e não funcional (segurança) | [`system-tests-selenium/`](../../../system-tests-selenium/) (`FinaryImportSeleniumTest`, `AcessoSemLoginSeleniumTest`) | Selenium WebDriver + JUnit 5 (Java), Page Object | 3 |

---

## 2. Decisões

### D1. Dois testes de integração, cada um com uma fronteira

A integração foi dividida em duas fronteiras, em vez de um único `@SpringBootTest` com a aplicação inteira:

- **Controller ↔ Spring MVC** (`@WebMvcTest`). Testa o que só existe com o framework rodando: binding de `multipart/form-data`, negociação de `Content-Type` (onde nasceu a issue #2), desserialização do JSON de mapeamento e tradução de exceções em códigos HTTP pelo `GlobalExceptionHandler`.
- **Serviço ↔ persistência** (`@DataJpaTest`). Testa o que só existe com banco: o esquema real criado pelo Flyway, o `FinaryPersistenceHelper` sem mock, as queries derivadas, o escopo por `member_id`, o `deleteAllInBatch` dos snapshots e a preservação de transações manuais.

**Alternativa descartada:** um `@SpringBootTest` completo. O contexto do Picsou sobe dezenas de beans que não têm relação com a funcionalidade, como o servidor MCP, os agendadores, clientes de bancos e corretoras e a chave AES obrigatória. O teste ficaria lento e frágil, e uma falha não diria *qual* integração quebrou. A integração de ponta a ponta já é coberta pelo E2E.

### D2. PostgreSQL real via Testcontainers, e não H2

A convenção do projeto ([`docs/conventions/testing.md`](../../../docs/conventions/testing.md)) prefere H2, mas aqui o H2 **não funciona**:

- as migrações Flyway usam `CREATE TYPE ... AS ENUM`, que não existe no H2;
- `Account.type` é mapeado como `NAMED_ENUM` (`columnDefinition = "account_type"`), então nem o `ddl-auto=create` do Hibernate gera o esquema no H2.

Contornar isso (criar `DOMAIN`s no H2, desligar o Flyway) testaria um esquema **diferente** do de produção, e um teste de integração existe justamente para pegar essas diferenças. Foi usado o mesmo padrão que o projeto já adota para PostgreSQL real:

- `@EnabledIf("dockerAvailable")`: a classe é **pulada** se não houver Docker, sem quebrar o `mvn test`. Com `PICSOU_REQUIRE_DOCKER_TESTS=true`, a falta de Docker vira falha;
- `api.version=1.44` (Docker Engine ≥ 28);
- `@DynamicPropertySource` aponta o datasource para o contêiner. O `spring-boot-testcontainers`/`@ServiceConnection` não está no `pom.xml`, e não foi preciso adicionar dependência.

Cada teste roda dentro da transação do `@DataJpaTest`, que é **desfeita** ao final, então os testes não interferem uns nos outros. `TestEntityManager.flush()/clear()` antes das verificações garante que os dados vêm do banco, e não do cache de 1º nível do Hibernate.

### D3. No teste HTTP, o serviço é mock e os filtros de segurança ficam de fora

- **Serviço mockado (`@MockitoBean`):** a lógica de importação já é coberta pelos unitários e pelo teste de integração do serviço. Aqui interessa o contrato HTTP, e com o mock dá para forçar cada exceção (400, 404) de forma determinística.
- **Filtros JWT, Remember Me, AccessKey e Setup excluídos, com `addFilters = false`:** eles dependem de beans de segurança (`JwtUtil`, repositórios de sessão). A autenticação real é exercida no E2E, que faz login de verdade.
- **`@MockitoBean JpaMetamodelMappingContext`:** o `@EnableJpaAuditing` fica na classe principal (`PicsouApplication`) e é carregado em qualquer *slice*. Sem JPA no slice web, o contexto de mapeamento precisa ser simulado. É o contorno padrão do Spring Boot para esse caso.

**Desvio consciente da convenção:** `docs/conventions/testing.md` diz que o projeto não usa MockMvc e testa controllers com Mockito puro. Isso vale para *testes unitários* de controller. O requisito aqui é *integração*, e chamar o método do controller diretamente não exercita o binding nem a negociação de Content-Type, que foi exatamente onde a issue #2 apareceu.

### D4. Planilhas geradas no próprio teste (Apache POI)

O teste de integração monta o .xlsx em memória com `XSSFWorkbook`, a mesma biblioteca que o serviço usa para ler. Assim cada teste mostra, no próprio código, os dados de entrada que justificam os valores esperados (por exemplo, a reconstrução do saldo: hoje 1000; antes de −200 em 05/03, 1200; antes de +500 em 01/03, 700). Nenhum arquivo binário opaco fica versionado só para o backend.

### D5. E2E contra a aplicação real, numa suíte separada

A suíte Playwright que já existia (`frontend/e2e/`, `playwright.config.ts`) roda em **modo demo**: as chamadas `/api/*` são respondidas por um interceptor no navegador (`src/demo/`), e `/finary/preview` devolve dados fixos. Isso testa só o frontend, não é teste de sistema.

Por isso foi criada uma suíte própria:

- pasta `frontend/e2e-system/` e config [`playwright.system.config.ts`](../../../frontend/playwright.system.config.ts), sem `webServer` e apontando para o **frontend** da instância real (`PICSOU_URL`, padrão `https://localhost:5173`, o Vite de desenvolvimento, que repassa `/api` ao Spring). Não pode ser o backend sozinho (`:8080`): ali `/login` é uma rota da API e responde 401 em JSON;
- separada para que o `bun run test:e2e` da suíte demo continue funcionando sem backend;
- `workers: 1` porque os testes escrevem no banco compartilhado;
- credenciais vindas de **variáveis de ambiente** (`E2E_USERNAME`, `E2E_PASSWORD`), nunca no código. Sem elas, os testes são pulados com uma mensagem explicativa;
- **login uma única vez**, num projeto `setup` do Playwright ([`auth.setup.ts`](../../../frontend/e2e-system/auth.setup.ts)), e a sessão é reaproveitada por todos os testes (`storageState`). A primeira versão logava antes de cada teste e esbarrou no limite do backend de 5 logins a cada 15 minutos (Bucket4j): o 5º teste recebia "Trop de tentatives". Um requisito de segurança do sistema mudou o projeto do teste;
- o mesmo `setup` marca como já visto o modal de primeiro acesso ("Choisis le style de ta sidebar"), que cobre a página e esconde o resto da árvore de acessibilidade.

**Ferramentas: Playwright e Selenium.** Foi uma escolha automatizar os testes de sistema com as duas ferramentas, porque cada uma tem um motivo para estar aqui:

- **Selenium WebDriver** (Java + JUnit 5, [`system-tests-selenium/`](../../../system-tests-selenium/)) é a ferramenta apresentada em aula (Aula 19), e a suíte segue esse formato: `WebDriver`, `By`, `WebElement`, esperas explícitas com `WebDriverWait` (sem `Thread.sleep`) e **Page Objects** (`LoginPage`, `FinaryImportPage`, `AccountsPage`). É um projeto Maven separado, para não rodar no `mvn test` do backend, que não sobe a aplicação. Além dos casos funcionais, tem um teste não funcional de **segurança** (acesso sem login), descrito na seção 3.4.
- **Playwright** já faz parte do repositório do Picsou (dependência e suíte existentes), então a suíte nova segue o padrão do projeto. Ele espera os elementos automaticamente, permite interceptar e inspecionar as requisições de rede (usado para conferir o `multipart/form-data` da issue #2 e os contadores no JSON) e gera trace e screenshot. Os testes não funcionais de limite de upload (L8) ficaram nele, porque usam a API autenticada do navegador.

### D6. O E2E verifica a rede e o banco, e não só a tela

- **Regressão da issue #2:** o teste confere que a requisição de preview saiu com `Content-Type: multipart/form-data` e recebeu 200.
- **Contadores conferidos duas vezes:** na resposta JSON de `/api/finary/import` e na tela de resultado.
- **Efeito real:** depois da importação, o teste navega para `/accounts` e confere que a conta criada aparece e que a conta ignorada (SKIP) não aparece.
- **Repetível:** o `afterEach` apaga, via `DELETE /api/accounts/{id}`, as contas criadas (os IDs vêm da resposta do import).

### D7a. Rollback testado sem a transação do teste e com um mock que falha

`FinaryImportServiceIT` roda cada teste dentro da transação do `@DataJpaTest`, que **esconde** o rollback do serviço (tudo é desfeito no fim, de qualquer jeito). O requisito RQ-CF-1 (ISO/IEC 25010, recuperabilidade: "se a gravação falhar no meio, nada fica gravado") tem por isso uma classe própria, `FinaryImportRollbackIT`, que:

- desliga a transação do teste (`@Transactional(propagation = NOT_SUPPORTED)`), para o `@Transactional` de `executeImport` ser a transação real;
- substitui só o `FinaryPersistenceHelper` por um mock que **falha ao gravar a 2ª conta** (o "mock que falha" da Aula 13). Banco, repositórios e gerenciador de transação são reais;
- confere no banco que a 1ª conta, já salva antes da falha, **não ficou gravada**;
- tem um **controle negativo** (sem falha, as duas contas são gravadas), que mostra que o teste não passa por acaso;
- limpa os dados no `@AfterEach`, já que aqui não há rollback automático.

### D7. Dados do E2E com nomes próprios

A planilha [`e2e-system/fixtures/finary_e2e.xlsx`](../../../frontend/e2e-system/fixtures/finary_e2e.xlsx) usa contas prefixadas com `E2E` para não colidir com dados reais da instância. As datas ficam gravadas como **texto** `yyyy-MM-dd`, o único formato aceito hoje (ver issue #9). O caso de arquivo inválido usa um texto com extensão `.xlsx` ([`nao_e_planilha.xlsx`](../../../frontend/e2e-system/fixtures/nao_e_planilha.xlsx)), para passar pelo `accept=".xlsx"` do input e chegar ao backend.

---

## 3. Casos de teste

### 3.1 Integração HTTP (`FinaryImportControllerIT`)

| # | Caso | Entrada | Resultado esperado | Técnica |
|---|---|---|---|---|
| IH-01 | Upload multipart válido | `multipart/form-data` com a parte `file` | 200, JSON com `fileToken`; serviço chamado com o arquivo e o `memberId` vindo do `UserContext` | Funcional (classe válida) |
| IH-02 | Content-Type JSON no preview | `application/json` | **415**; serviço não chamado | Baseada em defeito (regressão #2) |
| IH-03 | Multipart sem a parte `file` | só um parâmetro `other` | 400; serviço não chamado | Funcional (classe inválida) |
| IH-04 | Arquivo não é planilha | serviço lança `IllegalArgumentException` | 400, `detail` com a mensagem | Funcional + mapeamento de exceção |
| IH-05 | Import válido | JSON com CREATE_NEW e SKIP | 200 com contadores; JSON desserializado corretamente (enum, `newAccount`) | Funcional |
| IH-06 | Token expirado | serviço lança `IllegalArgumentException` | 400 com a mensagem | Funcional (classe inválida) |
| IH-07 | Membro inexistente | serviço lança `ResourceNotFoundException` | 404 | Funcional (classe inválida) |
| IH-08 | JSON malformado | `{not json` | 400; serviço não chamado | Valor inválido / robustez |

### 3.2 Integração serviço + banco (`FinaryImportServiceIT`)

| # | Caso | Verificação no banco |
|---|---|---|
| IS-01 | Preview e depois CREATE_NEW + SKIP | 1 conta (nome, tipo, `externalAccountId = finary_Checkings_conta_corrente`, `isManual`, saldo); 2 transações; 3 snapshots com saldo reconstruído (700 → 1200 → 1000); conta ignorada não criada |
| IS-02 | Reimportação com MAP_EXISTING (2×) | Transações importadas substituídas, sem duplicar; transação **manual** preservada; a importação antiga (`isManual=false`) removida |
| IS-03 | Escopo por membro | O preview só lista contas do próprio membro; MAP_EXISTING para a conta de outro membro → exceção, sem tocar nos dados dela |
| IS-04 | Token de uso único | O 2º `executeImport` com o mesmo token → "Preview expired"; continua existindo só 1 conta |
| IS-05 | Membro inexistente | `ResourceNotFoundException`; nada gravado |
| IS-06 | Conta sem transações | 1 único snapshot (hoje = saldo do arquivo); 0 transações |
| IS-07 (L6) | Transação com a data de hoje | Um único snapshot de hoje (o âncora), com o saldo do arquivo |
| IS-08 (L9, S15) | Duas transações na mesma data | Um snapshot para a data, com o efeito das duas somado (1000 → 850) |
| IS-09 (L10, S16 a S18) | Saldo 100 e transação de 100,01 / 100,00 / 99,99 | Saldo passado −0,01 / 0 / 0,01 (limite de **saída**) |
| RB-01 | Falha ao gravar a 2ª conta (`FinaryImportRollbackIT`) | Nenhuma conta do membro no banco: a 1ª foi desfeita |
| RB-02 | Controle negativo, sem falha | As 2 contas gravadas |

### 3.3 Sistema / E2E com Playwright (`finary-import.spec.ts`)

| # | Caso | Passos | Resultado esperado |
|---|---|---|---|
| E2E-01 | Importação com criação de conta (automatiza o **dd-3** do TestLink) | Login → `/sync?tab=finary` → upload de `finary_e2e.xlsx` → "Ignorer" na poupança → "Importer" | Preview multipart com 200; cartões com "2 tx" e "0 tx"; resultado com 1 conta criada e 2 transações; a conta aparece em `/accounts` e a poupança não |
| E2E-02 | Arquivo inválido | Login → aba Finary → upload de `nao_e_planilha.xlsx` | Preview com 400; mensagem "That file isn't a valid Excel spreadsheet (.xlsx)." visível; o assistente continua no passo 1 |
| E2E-03 (L8, não funcional) | Upload de 500 KB | `POST /api/finary/preview` autenticado | 400: o tamanho é aceito e o conteúdo é recusado |
| E2E-04 (L8, não funcional) | Upload de 5 MB (dentro do limite de 10 MB) | Idem | Esperado 400. Passa no ambiente de desenvolvimento (sem nginx). **No deploy Docker: 413 do nginx** ([Issue #24](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/24)). O teste lê o cabeçalho `Server` e, se for nginx, se marca com `test.fail` |
| E2E-05 (L8, não funcional) | Upload de 10 MB + 1 byte | Idem | 413 |

E2E-03 a E2E-05 são o **teste de requisito não funcional** (Segurança/resistência, RQ-SE-3) pedido como opcional no enunciado. Eles usam a API autenticada do próprio navegador (`page.request`), porque o limite é do servidor, não da tela.

### 3.4 Sistema / E2E com Selenium (`system-tests-selenium/`)

| ID | Caso | Passos | Resultado esperado |
|---|---|---|---|
| SEL-01 (**E2E**, = E2E-01) | Importação com criação de conta | `LoginPage` → `FinaryImportPage`: upload de `finary_e2e.xlsx` → "Ignorer" na poupança → "Importer" → `AccountsPage` | Cartões com "2 tx" e "0 tx"; resultado com 1 conta criada, 1 ignorada e 2 transações; a conta aparece em `/accounts` e a poupança não |
| SEL-02 (= E2E-02) | Arquivo inválido | Upload de `nao_e_planilha.xlsx` | Mensagem "That file isn't a valid Excel spreadsheet (.xlsx)." e o assistente continua no passo 1 |
| SEL-03 (não funcional, segurança) | Acesso sem login | Navegador novo, sem cookies → `/sync?tab=finary`; depois `GET /api/accounts` de dentro do navegador | Redireciona para `/login`; a API responde 401 ou 403 (autenticidade: "quem diz que é, é", Aula 14) |

Como no Playwright, o login é feito uma vez por classe (limite de 5 logins a cada 15 minutos), e as contas "E2E …" são apagadas pela API antes e depois de cada teste, para a suíte poder ser repetida.

---

## 4. Como executar

> **Testes de sistema (Playwright e Selenium) precisam da aplicação no ar.** Eles não sobem nada: abrem um navegador e usam o Picsou que já estiver rodando (banco, backend e frontend), com um usuário já criado. O passo a passo, do zero, está no [README do `system-tests-selenium`](../../../system-tests-selenium/README.md#como-rodar): subir o backend com `docker compose -f docker/docker-compose.yml build app` e `... up -d`, o frontend com `bun run dev`, criar o usuário pelo assistente em https://localhost:5173 e rodar. Os mesmos passos 1 e 2 valem para o Playwright.

```bash
# Todos os testes de integração (*IT): o failsafe roda na fase verify, depois dos unitários
cd backend
mvn verify
# Os 2 ITs com PostgreSQL precisam de Docker acessível sem sudo; sem Docker, eles são pulados.

# Só uma classe de integração (os unitários rodam antes, na fase test)
mvn verify -Dit.test=FinaryImportControllerIT
# Se o Docker pedir sudo (snap): sudo groupadd docker; sudo usermod -aG docker $USER;
#   sudo snap restart docker. Depois, abrir um terminal novo.

# Sistema / E2E: backend (mvn spring-boot:run) e frontend (bun run dev) rodando
cd frontend
bun --bun x playwright install chromium          # uma vez
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> \
  bun --bun x playwright test -c playwright.system.config.ts
# Contra o deploy Docker (nginx): acrescente PICSOU_URL=<url do frontend publicado>
# Relatório HTML: frontend/playwright-report-system/index.html
```

```bash
# Sistema / E2E com Selenium (mesma aplicação no ar; o Selenium Manager baixa Chrome e driver)
cd system-tests-selenium
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> mvn test
# PICSOU_URL=<url do frontend> (padrão https://localhost:5173) · HEADLESS=false para ver o navegador
# Prints: system-tests-selenium/target/screenshots/
```

> **A URL tem de ser uma origem permitida.** Ao rodar contra o container Docker pela porta 8080 (`PICSOU_URL=http://localhost:8080`), o login foi recusado com "Vous n'avez pas l'autorisation d'effectuer cette action" (HTTP 403). A instância só aceita a origem configurada no assistente de instalação (`https://localhost:5173`), e o backend trata qualquer outra como *cross-origin* (fail closed, ver `docs/features/security-cors-cookies.md`). Não é defeito: é o controle de origem funcionando. A solução foi rodar pelo Vite (`bun run dev`), que repassa `/api` ao container.

> `bun --bun` força o runtime do Bun. O Node do sistema (v12) é antigo demais para o Playwright e o TypeScript.

---

## 5. Resultados da execução

> **Por que `mvn verify` e não `mvn test`:** o surefire (fase `test`) só reconhece as classes `*Test`. As classes `*IT` ficam com o **failsafe**, nas fases `integration-test` e `verify`, a mesma separação que a Aula 24 mostra no ciclo de vida do Maven. Até 04/12/2026, o failsafe não estava declarado no `pom.xml`, e os ITs só rodavam chamados pelo nome com `-Dtest`. Agora estão no build: `mvn verify` rodou 193 unitários e depois os 21 de integração, com BUILD SUCCESS. Decisão registrada no [ADR](../../../docs/decisions/2026-12-04-integration-tests-failsafe-verify.md).

| Suíte | Data | Resultado |
|---|---|---|
| `FinaryImportControllerIT` | 04/12/2026 | **8/8 passando** |
| `FinaryImportServiceIT` | 04/12/2026 | **11/11 passando** com PostgreSQL 16 real (Testcontainers), em cerca de 18 s. A primeira execução falhou em 2 casos por um defeito **do teste**: comparava `BigDecimal` com `equals`, que considera a escala (`-2E+2` ≠ `-200`). Corrigi o teste para comparar o valor (`toPlainString` depois de `stripTrailingZeros`) |
| `FinaryImportRollbackIT` | 04/12/2026 | **2/2 passando**: a falha no meio desfaz tudo, e o controle negativo grava as 2 contas |
| `finary-import.spec.ts` | 04/12/2026 | **5/5 passando** (+ o login do `setup`), contra o ambiente de desenvolvimento (Vite HTTPS → Spring → PostgreSQL), em 9,4 s. A 1ª execução falhou por três motivos do **teste**, não do sistema: URL do backend em vez da do frontend, o modal de primeiro acesso e o limite de logins (ver D5). Ver os prints na seção 5.1 |
| `finary-import.spec.ts` (2ª execução, com um print por passo) | 05/12/2026 | **5/5 passando** (+ o login do `setup`), no mesmo ambiente, em 10,3 s. O spec passou a anexar ao relatório HTML um print de cada passo do fluxo (função `registrar`) |
| Selenium (`FinaryImportSeleniumTest`, `AcessoSemLoginSeleniumTest`) | 06/12/2026 | **3/3 passando** (SEL-01 a SEL-03), pelo Vite HTTPS → container Docker (Spring + PostgreSQL). A 1ª execução, direto em `http://localhost:8080`, falhou no login por causa da origem (ver a nota da seção 4). Prints na seção 5.2 |
| Verificação manual do limite de upload | 04/12/2026 | `curl` contra a instância: 900 KB → 401 (chegou ao backend), 1,1 MB → **413**, 5 MB → **413** (nginx) |

**Reexecução de 05/12/2026** (`mvn verify`, só as classes do Finary): **21/21 passando** em 27 s (8 HTTP + 11 PostgreSQL + 2 rollback), junto com os 92 unitários (87 passando e 5 `@Disabled` de defeito). Prints do relatório do failsafe: [resumo por classe](prints/integracao/integracao_failsafe_resumo.png) e [lista de casos](prints/integracao/integracao_failsafe_casos.png).

![Testes de integração: 21/21 passando](prints/integracao/integracao_failsafe_resumo.png)

### 5.1 Prints do teste de sistema com Playwright (05/12/2026)

Os prints de tela são gerados pelo próprio teste (`registrar(page, nome)` em `finary-import.spec.ts`). Cada um fica anexado ao relatório HTML do Playwright (`frontend/playwright-report-system/`) e em `frontend/test-results/`.

**Relatório**

| Print | O que mostra |
|---|---|
| [Visão geral](prints/sistema_e2e/e2e_relatorio_playwright.png) | 6/6 passando: o login do `setup` e os 5 casos, com tempo de cada um |
| [Detalhe do E2E-01](prints/sistema_e2e/e2e_relatorio_detalhe_importacao.png) | Os passos executados pelo Playwright: navegação, `waitForResponse` do preview e do import, as asserções de status HTTP e do corpo JSON, e os 5 prints anexados |
| [Detalhe do E2E-05](prints/sistema_e2e/e2e_relatorio_detalhe_413.png) | Teste não funcional, sem tela: um `POST /api/finary/preview` com 10 MB + 1 byte e a asserção do status 413 |

**E2E-01: importação com criação de conta (fluxo do dd-3)**

| # | Print | O que mostra |
|---|---|---|
| 1 | [Passo 1, upload](prints/sistema_e2e/e2e_01_passo1_upload.png) | Aba Finary da tela Synchronisation, com a área "Importer un fichier Finary (.xlsx)" |
| 2 | [Passo 2, mapeamento](prints/sistema_e2e/e2e_02_passo2_mapeamento.png) | As duas contas lidas da planilha: "E2E Conta Finary" (1000,00 €, 2 tx) e "E2E Poupanca Finary" (2500,00 €), as duas com a ação padrão "Créer un nouveau compte" |
| 3 | [Passo 2, poupança ignorada](prints/sistema_e2e/e2e_03_passo2_poupanca_ignorada.png) | "Ignorer" marcado na poupança (0 tx), antes de clicar em "Importer" |
| 4 | [Passo 3, resultado](prints/sistema_e2e/e2e_04_passo3_resultado.png) | 1 conta criada, 0 mapeadas, 1 ignorada e 2 transações importadas |
| 5 | [Conta em Comptes](prints/sistema_e2e/e2e_05_comptes_conta_criada.png) | A conta criada aparece em `/accounts` com o saldo de 1000,00 €, e a poupança ignorada não aparece |

**E2E-02: arquivo inválido**

| Print | O que mostra |
|---|---|
| [Erro de arquivo inválido](prints/sistema_e2e/e2e_06_erro_arquivo_invalido.png) | A mensagem "That file isn't a valid Excel spreadsheet (.xlsx)." e o assistente parado no passo 1 |

![E2E-01, passo 2: mapeamento](prints/sistema_e2e/e2e_02_passo2_mapeamento.png)

![E2E-01, passo 3: resultado da importação](prints/sistema_e2e/e2e_04_passo3_resultado.png)

### 5.2 Prints do teste de sistema com Selenium (06/12/2026)

Gerados pelo próprio teste (`DriverFactory.screenshot`) em `system-tests-selenium/target/screenshots/` e copiados para cá.

| # | Print | O que mostra |
|---|---|---|
| 1 | [SEL-01, passo 1](prints/sistema_e2e/selenium_01_passo1_upload.png) | Aba Finary, área de upload |
| 2 | [SEL-01, passo 2](prints/sistema_e2e/selenium_02_passo2_mapeamento.png) | As duas contas da planilha, com "2 tx" e "0 tx" |
| 3 | [SEL-01, poupança ignorada](prints/sistema_e2e/selenium_03_passo2_poupanca_ignorada.png) | "Ignorer" marcado na poupança |
| 4 | [SEL-01, resultado](prints/sistema_e2e/selenium_04_passo3_resultado.png) | 1 conta criada, 0 mapeadas, 1 ignorada, 2 transações |
| 5 | [SEL-01, conta em Comptes](prints/sistema_e2e/selenium_05_comptes_conta_criada.png) | "E2E Conta Finary" (1000,00 €) na lista de contas |
| 6 | [SEL-02, arquivo inválido](prints/sistema_e2e/selenium_06_erro_arquivo_invalido.png) | Mensagem de erro e o assistente no passo 1 |
| 7 | [SEL-03, sem login](prints/sistema_e2e/selenium_07_sem_login_redireciona.png) | Visitante sem sessão levado para a tela de login |

![SEL-01, passo 3: resultado da importação (Selenium)](prints/sistema_e2e/selenium_04_passo3_resultado.png)

## 6. Defeitos encontrados nesta etapa

| Defeito | Onde apareceu | Issue |
|---|---|---|
| MAP_EXISTING (.xlsx) não atualiza o saldo da conta existente, ao contrário da documentação e do caminho pela API | Leitura da especificação durante o projeto dos casos IS; confirmado em teste unitário | [Issue #23](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/23) |
| Uploads acima de ~1 MB recebem 413 do nginx (limite declarado: 10 MB) | Valor limite L8, teste de sistema | [Issue #24](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/24) |
