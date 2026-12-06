# Relatório de Testes de Sistema E2E — Selenium WebDriver + POM

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE)  
**Autora:** Carolina Falcão  
**Projeto E2E:** [`e2e-selenium/`](../e2e-selenium/) (Maven independente, Java 21, Selenium WebDriver 4.27, JUnit 5)
**Classe de Teste:** [`CompartilhamentoMetaFamiliarE2ETest.java`](../e2e-selenium/src/test/java/com/picsou/e2e/tests/CompartilhamentoMetaFamiliarE2ETest.java)  
**Link Geral:** [← Voltar ao Índice da Entrega 2](../README.md)

---

## 1. Justificativa de Ferramenta e Escopo na Pirâmide de Testes (Aulas 14 e 19)

Embora o repositório original do Picsou Finance possua testes legados em Playwright, eles não foram desenvolvidos pelo grupo e não seguem a arquitetura exigida pela disciplina (ausência de Page Object Model e stack Java/Selenium). Portanto, foi construído um projeto dedicado em **Selenium WebDriver (Java 21 + JUnit 5)** focado no fluxo crítico de negócio da integrante — o espelho automatizado ponta a ponta do caso manual TestLink `dd-4` (*"Criação e compartilhamento de meta familiar"*).

Seguindo a **Pirâmide de Testes**, regras unitárias de ponderação/permissão permanecem na suíte unitária (`FamilyViewServiceTest`), integrações de banco e contratos HTTP ficam na suíte de integração (`FamilyViewServiceIT`), e o teste E2E valida o sistema real completo (frontend React + backend Spring Boot + PostgreSQL) em navegador Chrome real.

---

## 2. Aderência às Boas Práticas Exigidas (Selenium + POM)

| Diretriz da Disciplina | Implementação em `e2e-selenium/` |
| :--- | :--- |
| **Page Object Model (POM) estrito** | Cada tela possui sua classe dedicada sob `pages/` (`LoginPage`, `SidebarComponent`, `GoalsPage`, `FamilySettingsPage`, `FamilyDashboardPage`). **Regra absoluta cumprida: nenhuma asserção (`assert*`) existe dentro dos Page Objects** — todas ficam exclusivamente em `CompartilhamentoMetaFamiliarE2ETest`. |
| **Isolamento de Sessão** | `WebDriver` instanciado em `@BeforeEach` (`DriverFactory.criarChrome()`) e encerrado em `@AfterEach` (`driver.quit()`). |
| **Sincronização (Explicit Waits)** | Uso exclusivo de `WebDriverWait` + `ExpectedConditions` em `BasePage`. **Zero `Thread.sleep()`** e **zero *Implicit Wait*** configurado. |
| **Localizadores Resilientes** | Prioridade para `By.id` (`username`, `password`, `goal-name`, `goal-target`, `goal-deadline`), atributos CSS semânticos (`a[href='/goals']`, `button[aria-label=...]`, `button[type='submit']`, `[role='dialog']`) e XPath relativo semântico por `data-slot='card'`. **Zero XPath absoluto (`/html/body/...`).** |
| **Fixture Idempotente** | `PicsouApiFixture` prepara pré-condições via REST API em `@BeforeAll` (conclui setup, cria conta bancária, ativa o segundo membro `ana.familia` e reseta o compartilhamento de metas para `NONE`) para garantir que o teste sempre exercite a ativação de `ALL` genuinamente pela UI. |

---

## 3. Fluxo Ponta a Ponta Validado e Evidências Passo a Passo

### Passo 1 — Login da Administradora (`carolina`) em `/login`
![Passo 1 - Login Admin](prints/01_login_admin.png)

### Passo 2 — Preenchimento do Formulário de Nova Meta em `/goals`
![Passo 2 - Formulário de Nova Meta](prints/02_formulario_nova_meta.png)

### Passo 3 — Confirmação da Meta Criada na Listagem (`/goals`)
*Asserção na classe de teste:* `assertTrue(goalsPage.contemMetaComNome(nomeMeta))`
![Passo 3 - Meta Criada](prints/03_meta_criada_na_lista.png)

### Passo 4 — Ativação do Compartilhamento de Metas como `ALL` (`Tout partager`) em `/settings/family`
*Asserção na classe de teste:* `assertTrue(settingsPage.compartilhamentoTodasAsMetasEstaAtivo())`
![Passo 4 - Compartilhamento ALL](prints/04_compartilhamento_metas_all.png)

### Passo 5 — Logout pela Interface e Login do Segundo Membro Familiar (`ana.familia`)
*Asserção após logout:* `assertTrue(loginAposLogout.estaNaTelaDeLogin())`
![Passo 5 - Login Membro](prints/05_login_membro_familia.png)

### Passo 6 — Visualização da Meta Compartilhada no Painel Familiar (`/family`)
*Asserções finais na classe de teste:* presença da meta `Reserva Familiar E2E ...`, identificação da proprietária `Carolina` e valor alvo `25 000,00 €` (interface no idioma padrão francês `fr-FR` do Picsou Finance).
![Passo 6 - Painel Familiar](prints/06_painel_familiar_meta_visivel.png)

---

## 4. Achados Durante a Automação E2E

1. **Comportamento de auto-expansão no componente `DateInput`:** ao digitar uma data de 4 dígitos no ano (ex.: `12/12/2028`), assim que os 2 primeiros dígitos do ano (`20`) são inseridos, a função `parseDate` (`if (yearStr.length === 2) year += 2000`) reescreve imediatamente o campo para `12/12/2020`, fazendo os dígitos seguintes (`28`) produzirem o valor inválido `12/12/202028`. Trata-se de um problema real de usabilidade na digitação rápida/automatizada de datas em desktop.
2. **Proteção de *Rate Limiting* (Bucket4j):** como cada execução E2E realiza 3 chamadas `POST /api/auth/login` (1 na fixture + 2 via navegador), execuções consecutivas em intervalo inferior a 1 minuto acionam o limite de segurança de 5 tentativas/minuto (HTTP `429`), comportamento consistente com o indicador **Q5** da especificação [ISO/IEC 25010](../iso25010_gqm/README.md).

---

## 5. Evidência de Execução e Como Reproduzir

```bash
cd doc_testes_carolina/trabalho_2/e2e-selenium
mvn test -Dbase.url=http://localhost:8080
```

```text
[INFO] Running com.picsou.e2e.tests.CompartilhamentoMetaFamiliarE2ETest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 19.79 s -- in com.picsou.e2e.tests.CompartilhamentoMetaFamiliarE2ETest
[INFO] BUILD SUCCESS
```
