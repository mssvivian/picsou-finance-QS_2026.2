# Documentação de Evidências — Trabalho Prático (Entrega 2) · COS482

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE — 2026.2)  
**Autora:** Carolina Falcão (Grupo DinDin)  
**Sistema sob Avaliação:** [Picsou Finance](../../README.md) — Módulo Familiar (`FamilyViewService` & `FamilyService`)  
**Escopo:** Entrega 2 (Testes Unitários com Dublês, 3 Técnicas de Teste + Mutação, Testes de Integração, Teste de Sistema E2E em Selenium, Inspeção SonarQube e Medidas ISO/IEC 25010 com GQM)  
**Índice Geral:** [← Voltar para `doc_testes_carolina/`](../README.md)

---

## 1. Visão Geral da Estrutura de Artefatos

```text
doc_testes_carolina/trabalho_2/
├── README.md                           <-- (Este arquivo) Índice unificado da Entrega 2
├── testes_unitarios_e_mutacao/
│   ├── README.md                       <-- Taxonomia de dublês, CE/AVL/Tabela de Decisão, JaCoCo e PITest (RIP)
│   ├── prints/                         <-- Prints JaCoCo e PITest (antes e depois)
│   ├── relatorio_jacoco/               <-- Relatório HTML navegável JaCoCo (40/40 branches = 100%)
│   ├── relatorio_pit_antes/            <-- Relatório HTML PITest linha de base (182/190 = 96%)
│   └── relatorio_pit_depois/           <-- Relatório HTML PITest final (190/190 = 100%)
├── testes_integracao/
│   └── README.md                       <-- Estratégia Bottom-Up, Testcontainers Postgres e 2 defeitos reais encontrados
├── testes_sistema_e2e/
│   ├── README.md                       <-- Arquitetura POM em Selenium WebDriver + análise do fluxo
│   └── prints/                         <-- 6 screenshots passo a passo gerados pelo Selenium
├── e2e-selenium/                       <-- Projeto Maven Selenium WebDriver + Page Object Model
├── inspecao_sonarqube/
│   ├── README.md                       <-- Análise estática, dívida técnica e refatoração de FamilyService.java
│   └── prints/                         <-- Prints SonarQube antes e depois (Dashboard, Issues e FamilyViewService)
└── iso25010_gqm/
    └── README.md                       <-- Medidas ISO/IEC 25010 prescritivas em GQM, escalas e trade-offs
```

---

## 2. Matriz Completa dos Requisitos da Entrega 2

| Requisito do Enunciado | Artefato de Código | Evidência / Relatório | Resultado Obtido |
| :--- | :--- | :--- | :--- |
| **1. Unitários ampliados com dublês (Mockito)** | [`FamilyViewServiceTest.java`](../../backend/src/test/java/com/picsou/service/FamilyViewServiceTest.java) | [Relatório Unitários & Mutação](testes_unitarios_e_mutacao/README.md) | **32 testes** (Stub, Mock, Dummy e Spy explicitados) |
| **2. Testes de Integração** | [`FamilyViewServiceIT.java`](../../backend/src/test/java/com/picsou/service/FamilyViewServiceIT.java) | [Relatório de Integração](testes_integracao/README.md) | **8 cenários Bottom-Up** (PostgreSQL 16 + Flyway + MockMvc); **2 defeitos reais** de fronteira descobertos |
| **3. Medidas ISO/IEC 25010 (GQM, escalas, prescritivo)** | — | [Especificação ISO 25010 / GQM](iso25010_gqm/README.md) | Segurança (Confidencialidade, Integridade, Autenticidade) + Corretude + Manutenibilidade, escalas e trade-offs |
| **4. Teste de Sistema E2E (Selenium + POM)** | [`e2e-selenium/`](e2e-selenium/) ([`CompartilhamentoMetaFamiliarE2ETest`](e2e-selenium/src/test/java/com/picsou/e2e/tests/CompartilhamentoMetaFamiliarE2ETest.java)) | [Relatório E2E + Prints](testes_sistema_e2e/README.md) | **1 fluxo crítico E2E** (5 Page Objects sem asserções, Explicit Waits, 6 prints passo a passo) |
| **5a. Técnica Funcional (Caixa-Preta)** | [`FamilyViewServiceTest.java`](../../backend/src/test/java/com/picsou/service/FamilyViewServiceTest.java) | [Seção 2.1 — Funcional](testes_unitarios_e_mutacao/README.md#21-técnica-funcional--caixa-preta-aulas-1718) | Classes de Equivalência sem mascaramento + AVL + Tabela de Decisão reduzida |
| **5b. Técnica Estrutural ($\ge 80\%$ Todas-Arestas)** | [`FamilyViewServiceTest.java`](../../backend/src/test/java/com/picsou/service/FamilyViewServiceTest.java) | [Relatório JaCoCo HTML](testes_unitarios_e_mutacao/relatorio_jacoco/com.picsou.service/FamilyViewService.html) | **100% Todas-Arestas (40/40 branches)** em `FamilyViewService` ($V(G) = 14$, $WMC = 24$) |
| **5c. Baseada em Defeitos ($\ge 80\%$ Mutação)** | [`FamilyViewServiceTest.java`](../../backend/src/test/java/com/picsou/service/FamilyViewServiceTest.java) | [Relatório PITest HTML](testes_unitarios_e_mutacao/relatorio_pit_depois/com.picsou.service/FamilyViewService.java.html) | **96% (182/190) $\rightarrow$ 100% (190/190)** em PITest `ALL` (8 sobreviventes analisados e mortos via RIP) |
| **6. Inspeção de Código-Fonte (SonarQube)** | [`FamilyService.java`](../../backend/src/main/java/com/picsou/service/FamilyService.java) + [`FamilyServiceTest.java`](../../backend/src/test/java/com/picsou/service/FamilyServiceTest.java) | [Relatório SonarQube](inspecao_sonarqube/README.md) | **4 issues (40 min) $\rightarrow$ 0 issues (0 min)** em `FamilyService.java` (`S2119` ×2, `S5850`, `S8786`) + prints antes/depois |

---

## 3. Como Reproduzir Todos os Testes

### Testes Unitários (`FamilyViewServiceTest` e `FamilyServiceTest`)
```bash
cd backend
mvn test -Dtest=FamilyViewServiceTest,FamilyServiceTest
```

### Testes de Integração (`FamilyViewServiceIT` — requer Docker ativo)
```bash
cd backend
mvn test -Dtest=FamilyViewServiceIT
```

### Teste de Sistema E2E (Selenium — requer Picsou rodando em `http://localhost:8080`)
```bash
cd doc_testes_carolina/trabalho_2/e2e-selenium
mvn test -Dbase.url=http://localhost:8080
```
