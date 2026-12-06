# Testes de Sistema E2E — Selenium WebDriver (COS482 · Entrega 2)

**Autora:** Carolina Falcão  
**Cenário automatizado:** Criação e compartilhamento de meta familiar (`CompartilhamentoMetaFamiliarE2ETest`, espelho automatizado do caso manual TestLink `dd-4` da Entrega 1).

## Arquitetura (Page Object Model — POM)

```text
e2e-selenium/
├── pom.xml                                        # Maven independente (Java 21, Selenium 4, JUnit 5)
└── src/test/java/com/picsou/e2e/
    ├── pages/                                     # Page Objects (ZERO asserções!)
    │   ├── BasePage.java                          # WebDriverWait (apenas Explicit Waits)
    │   ├── LoginPage.java                         # Tela /login
    │   ├── SidebarComponent.java                  # Navegação e logout pela interface
    │   ├── GoalsPage.java                         # Tela /goals (criação de meta)
    │   ├── FamilySettingsPage.java                # Tela /settings/family (compartilhamento ALL)
    │   └── FamilyDashboardPage.java               # Tela /family (leitura do card compartilhado)
    ├── support/
    │   ├── DriverFactory.java                     # ChromeDriver isolado, sem Implicit Wait
    │   ├── EvidenciaScreenshot.java               # Captura de PNGs em target/evidencias/
    │   └── PicsouApiFixture.java                  # Fixture idempotente via REST API
    └── tests/
        └── CompartilhamentoMetaFamiliarE2ETest.java  # Asserções exclusivas na classe de teste
```

## Diretrizes da Disciplina Atendidas
- **POM estrito:** nenhuma asserção dentro dos Page Objects.
- **Isolamento de sessão:** navegador instanciado no `@BeforeEach` e encerrado com `driver.quit()` no `@AfterEach`.
- **Sincronização:** exclusivamente *Explicit Waits* (`WebDriverWait` + `ExpectedConditions`); proibido `Thread.sleep()` e sem *Implicit Wait*.
- **Localizadores resilientes:** prioridade para `By.id`, CSS semântico e `aria-label`; nenhum XPath absoluto.

## Como Executar

Pré-requisitos: Java 21, Maven 3.9+, Google Chrome instalado e Picsou Finance rodando em `http://localhost:8080` (ou informe `-Dbase.url=...`).

```bash
cd doc_testes_carolina/trabalho_2/e2e-selenium
mvn test
# Para assistir no navegador visível:
mvn test -Dheadless=false
# Para outra URL:
mvn test -Dbase.url=http://localhost:8080
```

As evidências visuais (screenshots passo a passo) são geradas em `e2e-selenium/target/evidencias/`.
