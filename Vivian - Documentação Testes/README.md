# Documentação de Evidências de Testes de Software — COS482

**Disciplina:** Qualidade de Software (COS482), UFRJ 2026.2
**Autora:** Vivian Souza
**Projeto Avaliado:** [Picsou Finance](../README.md)
**Classe sob teste:** [`FinaryImportService`](../backend/src/main/java/com/picsou/service/FinaryImportService.java) (importação de dados do Finary)
**Escopo:** Trabalho 1 (Entrega 1) e Trabalho 2 (Entrega 2)
**Relatório do grupo:** [Relatório e Plano de Testes](https://docs.google.com/document/d/174YfA8uADoj7lZSMK4G4zfYv5K7SVFhMg249277UQ0E/edit?usp=sharing) (também citado no [README do projeto](../README.md))

---

## 1. Visão Geral

Este diretório reúne as evidências técnicas das duas entregas, uma pasta para cada. Dentro de cada entrega há uma pasta por tipo de teste, com um `README.md` próprio (o relatório) e os prints daquele assunto.

```
Vivian - Documentação Testes/
│
├── README.md                              <-- (Este arquivo) Panorama geral e índice
│
├── entrega1/                              <-- Trabalho 1
│   ├── testes_manuais/                    <-- Caixa-preta no TestLink (caso dd-3)
│   │   ├── README.md                      <-- Roteiro, passos e histórico das execuções
│   │   ├── finary_testlink_dummy.xlsx     <-- Planilha de entrada
│   │   ├── Vivian - Pré-visualização... (CREATE_NEW).xml   <-- Exportação do caso no TestLink
│   │   ├── prints/
│   │   │   ├── teste_1-falha/             <-- Prints da Execução 1
│   │   │   └── teste_2-sucesso/           <-- Prints da Execução 2
│   │   ├── teste_1-falha/                 <-- Relatório oficial do TestLink da Execução 1
│   │   └── teste_2-sucesso/               <-- Relatório oficial do TestLink da Execução 2
│   └── testes_automatizados/              <-- Caixa-branca: JUnit 5, McCabe, JaCoCo
│       ├── README.md                      <-- Relatório técnico e comandos
│       ├── GUIA_GRAFOS_FLUXO_CONTROLE.md  <-- Leitura dos grafos e caminhos básicos
│       ├── generate_cfgs.py               <-- Gera os grafos
│       └── grafos/                        <-- Grafos de fluxo de controle (DOT e PNG)
│
└── entrega2/                              <-- Trabalho 2
    ├── testes_unitarios/                  <-- Mockito e técnica funcional
    ├── ferramentas/                       <-- JaCoCo (todas-arestas), PIT (mutação), SonarQube
    │   └── prints/
    ├── testes_integracao_e_sistema/       <-- Integração (HTTP, PostgreSQL, rollback) e sistema (Playwright, Selenium)
    │   └── prints/
    │       ├── integracao/
    │       └── sistema_e2e/
    └── inspecao_sonarqube/                <-- Inspeção: antes, correções e depois
        └── prints/
```

O código dos testes fica no próprio projeto: `backend/src/test/` (unidade e integração), `frontend/e2e-system/` (sistema com Playwright) e `system-tests-selenium/` (sistema com Selenium).

---

## 2. Mapa Rápido das Entregas e Artefatos

### Entrega 1

| Dimensão de Qualidade | Artefato / Componente | Descrição / Destaques | Link Direto |
| :--- | :--- | :--- | :--- |
| **Classe de Alta Complexidade** | `FinaryImportService.java` | Importação de planilhas do Finary. $V(G)_{max} = 22$ (`parseXlsx`) e $WMC = 44$ | [Visualizar Código](../backend/src/main/java/com/picsou/service/FinaryImportService.java) |
| **Suíte de Testes Unitários** | `FinaryImportServiceTest.java` | 50 testes JUnit 5: 44 caminhos básicos de McCabe e 6 de robustez/defeito | [Visualizar Testes](../backend/src/test/java/com/picsou/service/FinaryImportServiceTest.java) |
| **Documentação dos Testes Automatizados** | `testes_automatizados/README.md` | Cálculo de $V(G)$, caminhos básicos e cobertura JaCoCo (100% de linhas e ramos) | [Abrir Documento](entrega1/testes_automatizados/README.md) |
| **Grafos de Fluxo de Controle** | `testes_automatizados/grafos/` | Grafos dos 5 métodos, em DOT e PNG, e o guia de leitura | [Abrir Guia](entrega1/testes_automatizados/GUIA_GRAFOS_FLUXO_CONTROLE.md) |
| **Caso de Teste Manual** | `testes_manuais/README.md` | Caso `dd-3`: pré-visualização e importação com criação de novas contas | [Abrir Documento](entrega1/testes_manuais/README.md) |
| **Evidência de Execução 1 (Falha)** | `ExecuçãoFalhaFinary.html` | Execução reprovada: HTTP 415 no upload, registrada como Issue #2 | [Abrir Pasta](entrega1/testes_manuais/teste_1-falha/) |
| **Evidência de Execução 2 (Sucesso)** | `ExecuçãoSucessoFinary.html` | Reteste depois da correção, aprovado em todos os passos | [Abrir Pasta](entrega1/testes_manuais/teste_2-sucesso/) |

### Entrega 2

| Item do Enunciado | Artefato / Componente | Descrição / Destaques | Link Direto |
| :--- | :--- | :--- | :--- |
| **Unitários com Mockito + técnica funcional** | `FinaryImportServiceFunctionalTest.java` | 42 testes com as dependências em `@Mock` (mock que falha, `ArgumentCaptor`, `verifyNoMoreInteractions`); classes de equivalência, valor-limite e tabela de decisão com matriz de rastreabilidade | [Abrir Documento](entrega2/testes_unitarios/README.md) |
| **Técnica estrutural (todas-arestas ≥ 80%)** | JaCoCo | 59/59 ramos (100%) em `FinaryImportService` | [Abrir Documento](entrega2/ferramentas/README.md) |
| **Técnica baseada em defeitos (mutação ≥ 80%)** | PIT | Escore de mutação de 95% (100% sem os mutantes equivalentes) | [Abrir Documento](entrega2/ferramentas/README.md) |
| **Testes de integração** | `FinaryImportControllerIT`, `FinaryImportServiceIT`, `FinaryImportRollbackIT` | 21/21 passando: 8 HTTP, 11 PostgreSQL real e 2 de rollback | [Abrir Documento](entrega2/testes_integracao_e_sistema/README.md) |
| **Testes de sistema e E2E** | `frontend/e2e-system/` (Playwright) e `system-tests-selenium/` (Selenium) | Fluxo completo de importação pela interface, arquivo inválido e requisitos não funcionais (limite de upload, acesso sem login) | [Abrir Documento](entrega2/testes_integracao_e_sistema/README.md) |
| **Medidas ISO/IEC 25010** | Relatório e Plano de Testes do grupo (Google Docs) | Escala, nível de cada característica com justificativa e requisitos verificáveis | [Abrir Relatório](https://docs.google.com/document/d/174YfA8uADoj7lZSMK4G4zfYv5K7SVFhMg249277UQ0E/edit?usp=sharing) |
| **Inspeção de código (SonarQube)** | `inspecao_sonarqube/README.md` | De 2 issues (S3776, S5850) para 0, com prints antes e depois | [Abrir Documento](entrega2/inspecao_sonarqube/README.md) |
| **Defeitos encontrados** | Issues #23 e #24 | MAP_EXISTING não atualiza o saldo; nginx corta uploads acima de 1 MB | [#23](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/23) · [#24](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/24) |

---

## 3. Síntese da Entrega 1

| Dimensão de Qualidade | Métrica / Alvo | Valor Obtido | Status |
|---|---|---|---|
| **Testes Manuais de Caixa-Preta (TestLink)** | Caso de teste ponta a ponta (`dd-3`) | 1 caso com ciclo completo de defeito: falha, Issue #2, correção e reteste com sucesso | Concluído |
| **Complexidade Ciclomática Ponderada (WMC)** | $\sum V(G)$ de todos os métodos | **44** | Analisado e coberto |
| **Caminhos Básicos de McCabe Cobertos** | Caminhos independentes | **44 / 44 (100%)** | Cobertura total |
| **Cobertura de Linhas (JaCoCo)** | Linhas de `FinaryImportService` | **163 / 163 (100%)** | Cobertura total |
| **Cobertura de Ramos (JaCoCo)** | Desvios condicionais | **65 / 65 (100%)** | Cobertura total |
| **Testes Unitários (JUnit 5)** | Caminhos básicos + extras | **50 testes** | 47 passando, 3 de defeito |
| **Defeitos Identificados em Caixa-Branca** | Testes de regressão `@Disabled` | **3 issues documentadas** | Com reprodução |

👉 **[Testes Manuais](entrega1/testes_manuais/README.md)** · **[Testes Automatizados](entrega1/testes_automatizados/README.md)**

---

## 4. Síntese da Entrega 2

| Item | Resultado |
|---|---|
| Inspeção (SonarQube) | 2 → **0 issues** em `FinaryImportService`; `parseXlsx` foi de V(G) 22 para 4 |
| Todas-arestas (JaCoCo) | **59/59 ramos (100%)**, 167/167 linhas depois da refatoração |
| Mutação (PIT) | **95%** (100% sem os equivalentes) |
| Integração | **21/21 passando** (`mvn verify`, failsafe) |
| Sistema (Playwright) | **5/5 passando**: 2 funcionais (1 E2E) e 3 não funcionais (limite de upload) |
| Sistema (Selenium) | **3/3 passando**: 2 funcionais (1 E2E) e 1 não funcional de segurança (acesso sem login) |
| ISO/IEC 25010 | 9 características com nível e justificativa, no [Relatório e Plano de Testes do grupo](https://docs.google.com/document/d/174YfA8uADoj7lZSMK4G4zfYv5K7SVFhMg249277UQ0E/edit?usp=sharing) |

### As três técnicas em cada nível de teste

| Técnica | Unidade | Integração | Sistema |
|---|---|---|---|
| **Funcional** (classes de equivalência, valor-limite, tabela de decisão) | `FinaryImportServiceFunctionalTest`: [seções 2 a 4](entrega2/testes_unitarios/README.md#2-classes-de-equivalência) | IH-01 a IH-08 e IS-01 a IS-09, com a técnica de cada caso: [seção 3](entrega2/testes_integracao_e_sistema/README.md#3-casos-de-teste) | E2E-01 a E2E-05 e SEL-01 a SEL-03, incluindo o valor-limite L8 do upload: [seções 3.3 e 3.4](entrega2/testes_integracao_e_sistema/README.md#33-sistema--e2e-com-playwright-finary-importspects) |
| **Estrutural** (todas-arestas ≥ 80%) | JaCoCo: 59/59 ramos (100%): [ferramentas/](entrega2/ferramentas/README.md#jacoco-cobertura) | — | — |
| **Baseada em defeitos** (mutação ≥ 80%) | PIT: 95%: [ferramentas/](entrega2/ferramentas/README.md#pit-mutação) | IH-02, regressão da issue #2 (HTTP 415) | E2E-01 confere o `multipart/form-data` (regressão da issue #2) |

A matriz que liga cada classe, regra e limite aos testes de todos os níveis está na [seção 5 de testes_unitarios/](entrega2/testes_unitarios/README.md#5-matriz-de-rastreabilidade).


---

## 5. Como Reproduzir os Resultados

```bash
# Estando na raiz do repositório:
cd backend
mvn test -Dtest=FinaryImportServiceTest                 # Entrega 1: unitários (caminhos básicos)
mvn test -Dtest=FinaryImportServiceFunctionalTest       # Entrega 2: técnica funcional (Mockito)
mvn verify                                              # unitários + integração (precisa de Docker)
# Mutação (PIT) e SonarQube: comandos em entrega2/ferramentas/README.md

# Sistema (precisa da aplicação no ar e de um usuário de teste)
cd ../frontend
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> bun --bun x playwright test -c playwright.system.config.ts
cd ../system-tests-selenium
E2E_USERNAME=<usuario> E2E_PASSWORD=<senha> mvn test
```

**Importação no TestLink:** em *Test Specification*, *Actions* → *Import Test Suite*, selecione o XML em [`entrega1/testes_manuais/`](entrega1/testes_manuais/).
