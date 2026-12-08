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

Um teste de sistema não sobe a aplicação: ele abre um navegador e usa o Picsou que já estiver
**rodando** ("no ar"), como uma pessoa faria. Por isso, antes do `mvn test`, é preciso ter o banco, o
backend e o frontend funcionando, e um usuário criado.

### Pré-requisitos (uma vez por máquina)

- Java 21 e Maven. As bibliotecas (Selenium, JUnit) vêm pelo `pom.xml`.
- Google Chrome **não** precisa estar instalado: o Selenium Manager baixa o Chrome e o chromedriver
  na primeira execução, em `~/.cache/selenium`.
- Docker (para o banco e o backend) e [Bun](https://bun.sh) (para o frontend).

### 1. Subir a aplicação (dois terminais)

```bash
# Terminal 1, na raiz do repositório: PostgreSQL + backend na porta 8080.
# O "build app" compila o backend e o frontend DESTE repositório na imagem do app. Sem ele, o Docker
# baixa a imagem publicada do projeto original. Os serviços auxiliares (corretoras) vêm prontos.
docker compose -f docker/docker-compose.yml build app
docker compose -f docker/docker-compose.yml up -d

# Terminal 2: frontend em https://localhost:5173 (repassa /api ao :8080)
cd frontend
bun install          # só na primeira vez
bun run dev
```

Alternativa sem Docker para o backend: PostgreSQL local na porta 5432 e
`cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev`.

### 2. Criar o usuário (só na primeira vez, com o banco vazio)

Abra **https://localhost:5173** no navegador e aceite o aviso de certificado: é um certificado
local, de desenvolvimento. O assistente de instalação (*setup wizard*) pede para criar o usuário
administrador. Esse usuário e essa senha são os valores de `E2E_USERNAME` e `E2E_PASSWORD`.

> **Faça a instalação por https://localhost:5173, não pelo http://localhost:8080.** O assistente guarda
> como origem permitida o endereço em que foi aberto, e o backend recusa qualquer outra. Se a instalação
> for feita pelo :8080, o teste pelo :5173 recebe "Vous n'avez pas l'autorisation…" (HTTP 403) no login.
> Pelo mesmo motivo, não use `PICSOU_URL=http://localhost:8080`.

### 3. Rodar os testes

```bash
cd system-tests-selenium
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> mvn test
# opcional: PICSOU_URL=<url do frontend> (padrão https://localhost:5173), HEADLESS=false para ver o navegador
```

Resultado esperado: `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`. Os prints de cada passo ficam
em `target/screenshots/`. Os testes apagam, antes e depois, as contas "E2E …" que criam, então podem ser
repetidos.

### Problemas comuns

| Sintoma | Causa | O que fazer |
|---|---|---|
| Testes de importação aparecem como *skipped* | `E2E_USERNAME`/`E2E_PASSWORD` não foram passados | Passe as duas variáveis. O teste de segurança roda mesmo sem elas |
| `TimeoutException` no login, print com "Vous n'avez pas l'autorisation" | Origem não permitida | Use https://localhost:5173 (ver o passo 2) |
| Login recusado com "Trop de tentatives" | Limite de 5 logins a cada 15 minutos | Aguarde 15 minutos |
| `ERR_CONNECTION_REFUSED` | Frontend ou backend fora do ar | Confira os dois terminais do passo 1 |
