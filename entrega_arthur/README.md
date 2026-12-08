# Documentação de Testes — Arthur Monteiro Senra
**Disciplina:** Qualidade de Software (COS482) — UFRJ 2026.2  
**Módulo / Classe Analisada:** `TransactionRowMapper` (`picsou-backend`)

---

## Visão Geral

Esta pasta consolida todo o material de garantia da qualidade, projeto de testes e evidências geradas para o componente de mapeamento de linhas CSV de transações de investimento (**`TransactionRowMapper`**). O trabalho abrange:

- **Entrega 1:** testes manuais de caixa-preta (TestLink) e testes unitários de caixa-branca (caminhos básicos de McCabe, $WMC = 39$, em `TransactionRowMapperTest`).
- **Trabalho 2 (Unitários):** ampliação e fortalecimento dos testes unitários com isolamento avançado via **Mockito**, **técnica funcional** (classes de equivalência, valores-limite e tabelas de decisão em `TransactionRowMapperFunctionalTest`), **técnica estrutural** (JaCoCo — critério todas-arestas) e **técnica baseada em defeitos** (teste de mutação com PIT).
- **Trabalho 2 (Integração):** suíte automatizada `*IT` (executada via Maven Failsafe em `mvn verify`) cobrindo 4 fronteiras de integração de `TransactionRowMapper`: pipeline CSV + `InstrumentFieldResolver`, camada HTTP (`@WebMvcTest` + `MockMvc` + Bucket4j), serviço + `HoldingComputeService` + **PostgreSQL 16 / Flyway** (Testcontainers) e rollback transacional.
- **Trabalho 2 (Sistema / E2E):** suíte automatizada ponta a ponta com **Playwright** (`frontend/e2e-system/csv-transaction-import.spec.ts`) executada contra a aplicação real (Chromium → Vite → Spring Boot → PostgreSQL 16), automatizando os requisitos funcionais (`RF-01` a `RF-08`) e os casos `TC-01` a `TC-05` do TestLink.
- **Trabalho 2 (Inspeção de Código — SonarQube):** análise estática local com **SonarQube Community Build v26.12** (perfil *Sonar way extended*), identificação e correção da issue `java:S3776` (complexidade cognitiva em `resolveSide` reduzida de 20 para 4), com revalidação integral de testes, JaCoCo e PIT.

```
entrega_arthur/
│
├── README.md                                             # Índice geral e resumo executivo (este arquivo)
├── SONARQUBE_INSPECAO.md                                 # Trabalho 2: inspeção SonarQube (antes, correção S3776, depois e prints)
│
├── prints/                                               # Capturas de tela do SonarQube (antes/depois), JaCoCo e PIT
│   ├── sonar_antes_issues.png
│   ├── sonar_antes_issue_S3776.png
│   ├── sonar_antes_medidas_complexidade_cognitiva.png
│   ├── sonar_antes_medidas_complexidade_ciclomatica.png
│   ├── sonar_depois_issues.png
│   ├── sonar_depois_codigo.png
│   ├── sonar_depois_medidas_complexidade_cognitiva.png
│   ├── sonar_depois_medidas_complexidade_ciclomatica.png
│   ├── jacoco_TransactionRowMapper.png
│   ├── pit_index.png
│   └── pit_TransactionRowMapper.png
│
├── testes_manuais/                                       # Testes Manuais (Caixa-Preta / TestLink)
│   ├── planilhas_teste/                                  # Planilhas de importação para reprodução dos testes
│   │   ├── tc01_caminho_feliz.csv
│   │   ├── tc02_quantidade_invalida.csv
│   │   ├── tc03_deducao_operacao_por_montante.csv
│   │   ├── tc04_preco_calculado_com_taxas.csv
│   │   └── tc05_moeda_conversao.csv
│   │
│   ├── prints/                                           # Registros dos testes realizados (tc01..tc05)
│   ├── relatorio_testlink.pdf                            # Relatório gerado pelo TestLink
│   └── especificacao_testes_manuais.md                   # Especificação dos testes manuais
│
├── testes_unitários/                                     # Testes Unitários (JUnit 5 / Mockito / JaCoCo / PIT)
│   ├── especificacao_testes_unitarios.md                 # Entrega 1: complexidade ciclomática e 39 testes de caminhos básicos
│   ├── especificacao_testes_unitarios_trab2.md           # Trabalho 2: Mockito, técnica funcional, JaCoCo (todas-arestas) e PIT (mutação)
│   ├── log_terminal.txt                                  # Log de execução da Entrega 1 (39 testes)
│   └── log_terminal_trab2.txt                            # Log de execução do Trabalho 2 (Surefire, JaCoCo e PIT)
│
├── testes_integração/                                    # Testes de Integração (*IT / Failsafe / MockMvc / Testcontainers)
│   ├── especificacao_testes_integracao_trab2.md          # Trabalho 2: fronteiras de integração, decisões e catálogo dos 24 casos *IT
│   └── log_terminal_integracao_trab2.txt                 # Log de execução do mvn verify (unitários + 24 integração)
│
└── testes_sistema/                                       # Testes de Sistema / E2E (Playwright contra aplicação real)
    ├── especificacao_testes_sistema_trab2.md             # Trabalho 2: justificativa Playwright vs. Selenium, RFs e 6 casos E2E
    ├── log_terminal_sistema_trab2.txt                    # Log de execução do Playwright (7/7 passando em 29,4 s)
    └── prints/                                           # 9 capturas de tela geradas automaticamente pelo Playwright
```

---

## Resumo Executivo das Métricas (Trabalho 2)

| Dimensão de Qualidade | Métrica / Critério | Entrega 1 (Antes) | Trabalho 2 (Final pós-SonarQube) | Meta |
|---|---|:---:|:---:|:---:|
| **Testes Unitários Automatizados (JUnit 5 + Mockito)** | Execuções passando (`*Test`) | 39 / 39 | **96 / 96** | — |
| **Técnica Funcional (Caixa-Preta)** | Classes de equivalência (E/S), AVL e Tabelas de Decisão | — | **100%** *(42 E, 9 S, 7 AVL, 14 regras)* | Completo |
| **Técnica Estrutural — JaCoCo (Todas-Arestas)** | Cobertura de ramos (*Branches*) | 61 / 62 (98,4%) | **66 / 66 (100,0%)** | ≥ 80% |
| **Técnica Estrutural — JaCoCo (Linhas / Instruções)** | Linhas e bytecode cobertos | 73/73 · 342/342 | **83/83 (100%) · 367/367 (100%)** | — |
| **Técnica Baseada em Defeitos — PIT (Mutação)** | Escore de mutação (*DEFAULTS*) | 40 / 47 (85%) | **52 / 52 (100%)** *(0 sobreviventes)* | ≥ 80% |
| **Testes de Integração Automatizados (Failsafe `*IT`)** | Pipeline CSV (6) + HTTP (9) + PostgreSQL/Flyway (7) + Rollback (2) | — | **24 / 24** | Completo |
| **Testes de Sistema / E2E (Playwright — App Real)** | `setup` (1) + `E2E-01` a `E2E-06` (`TC-01` a `TC-05` + `RF-01..RF-08`) | — | **7 / 7** *(29,4 s)* | Completo |
| **Inspeção Estática (SonarQube — *Sonar way extended*)** | Issues abertas / Complexidade cognitiva | 1 (`S3776`) / 40 *(máx 20)* | **0** / **35** *(máx 10; `resolveSide`: 4)* | 0 issues |

---

## Navegação Rápida

1. [Acessar Especificação dos Testes Manuais (Entrega 1)](testes_manuais/especificacao_testes_manuais.md)
2. [Acessar Especificação dos Testes Unitários — Entrega 1 (McCabe)](testes_unitários/especificacao_testes_unitarios.md)
3. [Acessar Especificação dos Testes Unitários — Trabalho 2 (Mockito, Funcional, JaCoCo e PIT)](testes_unitários/especificacao_testes_unitarios_trab2.md)
4. [Log de Execução — Unitários Trabalho 2 (Surefire, JaCoCo e PIT)](testes_unitários/log_terminal_trab2.txt)
5. [Acessar Especificação dos Testes de Integração — Trabalho 2 (`*IT`)](testes_integração/especificacao_testes_integracao_trab2.md)
6. [Log de Execução — Integração Trabalho 2 (`mvn verify`)](testes_integração/log_terminal_integracao_trab2.txt)
7. [Acessar Especificação dos Testes de Sistema — Trabalho 2 (Playwright / E2E)](testes_sistema/especificacao_testes_sistema_trab2.md)
8. [Log de Execução — Sistema Trabalho 2 (Playwright)](testes_sistema/log_terminal_sistema_trab2.txt)
9. [Inspeção de Código com SonarQube — Trabalho 2 (Antes, Correção S3776 e Depois)](SONARQUBE_INSPECAO.md)
10. [Prints (SonarQube antes/depois, JaCoCo e PIT)](prints/)
