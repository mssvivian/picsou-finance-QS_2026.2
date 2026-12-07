# Testes de sistema com Selenium WebDriver

COS482, Trabalho 2, Entrega 2: testes de sistema para requisitos funcionais com Selenium.
Este é um projeto Maven separado do backend porque precisa da aplicação inteira no ar
(frontend, backend e PostgreSQL). Assim ele não roda no `mvn test` do backend.

| Classe | Tipo | O que verifica |
|---|---|---|
| `FinaryImportSeleniumTest#importaPlanilhaECriaConta` | Funcional, **E2E** | login, upload do .xlsx, mapeamento (cria uma conta e ignora outra), resultado e a conta aparecendo em /accounts |
| `FinaryImportSeleniumTest#arquivoInvalidoMostraErro` | Funcional | arquivo que não é planilha: mostra o erro e fica no passo 1 |
| `AcessoSemLoginSeleniumTest` | Não funcional (segurança) | sem sessão: /sync redireciona para /login e `GET /api/accounts` responde 401 ou 403 |

Organização (Aula 19): `pages/` tem os Page Objects (`LoginPage`, `FinaryImportPage`, `AccountsPage`).
Toda espera é explícita, com `WebDriverWait`, e nenhum teste usa `Thread.sleep`. O driver vem do
Selenium Manager. As planilhas são as mesmas da suíte Playwright (`frontend/e2e-system/fixtures`).

## Como rodar

1. Suba a aplicação: `docker compose up`, ou `mvn spring-boot:run` mais `bun run dev`.
2. Rode:

```bash
cd system-tests-selenium
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> mvn test
# opcional: PICSOU_URL=<url do frontend> (padrão https://localhost:5173), HEADLESS=false para ver o navegador
```

> **Use a URL de uma origem permitida.** Com a instância Docker, `PICSOU_URL=http://localhost:8080` faz o login ser recusado ("Vous n'avez pas l'autorisation…", HTTP 403), porque o backend só aceita a origem configurada no assistente de instalação. Rode o `bun run dev` em `frontend/`, que repassa `/api` para o `:8080`, e use a URL padrão (`https://localhost:5173`).

Os prints de cada passo ficam em `target/screenshots/`. Sem `E2E_USERNAME`/`E2E_PASSWORD`, os
testes de importação são pulados. O teste de segurança não precisa de credenciais.
