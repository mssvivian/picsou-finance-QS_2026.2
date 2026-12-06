# Relatório de Inspeção de Código-Fonte e Dívida Técnica — SonarQube

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE)  
**Autora:** Carolina Falcão  
**Ferramenta:** SonarQube Community 26.12 (`sonar-maven-plugin:4.0.0.4121`, perfil *Sonar way core* — 263 regras Java ativas)  
**Classes inspecionadas (Domínio Familiar):**
* [`FamilyViewService.java`](../../../backend/src/main/java/com/picsou/service/FamilyViewService.java) (inspecionada: 0 issues abertas, 100% cobertura)
* [`FamilyService.java`](../../../backend/src/main/java/com/picsou/service/FamilyService.java) (**refatorada:** 4 issues / 40 min de esforço $\rightarrow$ **0 issues / 0 min**)
* Testes de regressão adicionados: [`FamilyServiceTest.java`](../../../backend/src/test/java/com/picsou/service/FamilyServiceTest.java)

**Link Geral:** [← Voltar ao Índice da Entrega 2](../README.md)

---

## 1. Fundamentação: Dívida Técnica (Aulas 8–9 e 24)

**Dívida técnica** não é sinônimo de defeito funcional nem de requisito faltando: trata-se do **custo extra (juros)** que alterações e manutenções futuras pagam em decorrência de decisões subótimas de projeto ou implementação tomadas no passado. Pagar dívida técnica de código significa refatorar estruturas frágeis, duplicadas ou inseguras mantendo o comportamento externo preservado e validado por testes automatizados.

---

## 2. Análise Antes das Correções (Linha de Base)

Na execução inicial do SonarQube sobre o `picsou-backend` (26k NCLOC):
* **Visão geral do projeto:** 33 apontamentos no perfil clássico (18 Bugs, 3 Vulnerabilities, 12 Code Smells; 145 min de dívida técnica estimada; cobertura global 4,3%).
* **Classe `FamilyViewService.java`:** apresentou **0 apontamentos** (0 Bugs, 0 Vulnerabilities, 0 Code Smells) e **100% de cobertura de linhas e branches** (com Complexidade Cognitiva = 43 registrada como ponto de atenção evolutivo).
* **Classe irmã `FamilyService.java` (mesmo módulo de gestão familiar):** apresentou **4 apontamentos relevantes (2 Reliability High / Critical Bugs + 2 Reliability Medium / Major Bug e Code Smell)**, totalizando **40 minutos de esforço estimado** em rotinas críticas de geração de tokens de autenticação e normalização de nomes de usuário (`deriveUsername`, diretamente ligada à Issue #18 da Entrega 1).

### Prints Antes das Correções

**Dashboard Geral do Projeto (Antes):**
![SonarQube Dashboard Antes](prints/01_sonar_dashboard_antes.png)

**Apontamentos na Classe `FamilyService.java` (Antes — 4 issues, 40 min effort):**
![SonarQube Issues FamilyService Antes](prints/02_sonar_issues_FamilyService_antes.png)

**Métricas de `FamilyViewService.java` (0 issues, 100% cobertura):**
![SonarQube FamilyViewService](prints/03_sonar_code_FamilyViewService.png)

---

## 3. Detalhamento dos Problemas Encontrados e Pagamento da Dívida Técnica em `FamilyService.java`

| # | Linha | Regra Sonar | Severidade / Tipo | Problema Original | O Que Mudou e Por Quê (Pagamento de Dívida Técnica) |
| :-: | :-: | :--- | :--- | :--- | :--- |
| 1 | L143 | `java:S2119` | **High (Critical Bug)** | `new SecureRandom().nextBytes(tokenBytes)` dentro de `resetPasswordToken` | Instanciar `SecureRandom` a cada requisição desperdiça recursos de inicialização/entropia do SO e duplica lógica de geração de tokens. **Mudança:** declarada constante estática *thread-safe* `private static final SecureRandom SECURE_RANDOM = new SecureRandom()` e extraído método coeso `generateHexToken()`. |
| 2 | L164 | `java:S2119` | **High (Critical Bug)** | `new SecureRandom().nextBytes(tokenBytes)` dentro de `generateActivationToken` | Mesma causa do item 1 + duplicação de código entre os dois fluxos de token. **Mudança:** reutilização de `generateHexToken()`, centralizando o tamanho do token (`TOKEN_BYTE_LENGTH = 32`) em um único ponto de manutenção. |
| 3 | L200 | `java:S5850` | **Medium (Major Bug)** | `.replaceAll("^\\.+|\\.+$", "")` em `deriveUsername` | Precedência ambígua entre âncoras `^`/`$` e alternância `|` dificulta leitura e aumenta o risco de bugs em futuras edições da expressão regular (juros de manutenção). **Mudança:** substituída por método explícito `stripEdgeDots(String)`. |
| 4 | L200 | `java:S8786` | **Medium (Major Code Smell)** | Mesma regex `^\\.+|\\.+$` com backtracking superlinear | O ramo `\\.+$` sofre *backtracking* quadrático sobre sequências longas de pontos não terminais (risco de degradação de desempenho / ReDoS em entradas malformadas). **Mudança:** `stripEdgeDots(String)` realiza varredura determinística de dois ponteiros em tempo estritamente linear **$O(n)$**, eliminando qualquer backtracking e tornando a intenção autoexplicativa. |

### Verificação de Não-Regressão
Foram adicionados testes unitários dedicados em [`FamilyServiceTest.java`](../../../backend/src/test/java/com/picsou/service/FamilyServiceTest.java) cobrindo geração de tokens hexadecimais de 64 caracteres distintos, normalização de acentos/pontos extremos e fallback `"user"` com resolução de colisões — e executadas novamente **toda a suíte unitária (157 testes)** e a **suíte de integração (`FamilyViewServiceIT`)**, todas verdes sem regressão.

---

## 4. Comparativo Antes vs. Depois

| Métrica | Antes | Depois | Variação |
| :--- | :---: | :---: | :---: |
| **Issues abertas em `FamilyService.java`** | **4** | **0** | **−4 (−100%)** |
| **Esforço estimado em `FamilyService.java`** | **40 min** | **0 min** | **−40 min** |
| Bugs totais no `picsou-backend` | 18 | 15 | −3 |
| Code Smells totais no `picsou-backend` | 12 | 11 | −1 |
| Dívida técnica total (`sqale_index`) | 145 min | 125 min | −20 min |
| Cobertura no *New Code* (linhas refatoradas) | — | **100%** | **Quality Gate Passed** |

### Prints Depois das Correções

**Issues em `FamilyService.java` (Depois — 0 issues, 0 effort):**
![SonarQube Issues FamilyService Depois](prints/05_sonar_issues_FamilyService_depois.png)

**Dashboard Geral — *New Code* (Depois — 0 New issues, 100% Coverage):**
![SonarQube Dashboard New Code Depois](prints/04_sonar_dashboard_depois.png)

**Dashboard Geral — *Overall Code* (Depois):**
![SonarQube Dashboard Overall Depois](prints/04b_sonar_dashboard_overall_depois.png)
