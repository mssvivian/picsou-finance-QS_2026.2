# Especificação de Testes de Integração (Trabalho 2): `TransactionRowMapper` e Importação CSV

**Disciplina:** Qualidade de Software (COS482) — UFRJ 2026.2  
**Autor:** Arthur Monteiro Senra  
**Classe central / Funcionalidade sob teste:** [`TransactionRowMapper.java`](../../backend/src/main/java/com/picsou/imports/TransactionRowMapper.java) integrada ao fluxo completo de importação CSV de transações de investimento (`POST /api/accounts/{id}/transactions/import/preview` e `POST /api/accounts/{id}/transactions/import`).  
**Referência metodológica:** [`Vivian - Documentação Testes/TESTES_INTEGRACAO_E_SISTEMA.md`](../../Vivian%20-%20Documenta%C3%A7%C3%A3o%20Testes/TESTES_INTEGRACAO_E_SISTEMA.md) e [`docs/conventions/testing.md`](../../docs/conventions/testing.md).

Este documento registra **o que** foi testado em nível de integração (`*IT`), **como** cada fronteira foi construída e **por quê** (decisões arquiteturais e alternativas descartadas). Os testes unitários estão documentados em [`testes_unitários/especificacao_testes_unitarios_trab2.md`](../testes_unitários/especificacao_testes_unitarios_trab2.md).

---

## 1. Visão Geral: O Que Cada Nível Isola

```text
                        Spring MVC ─► TransactionImportController ─► TransactionImportService ─► TransactionRowMapper ─► InstrumentFieldResolver ─► OpenFigiIsinConverter
                                                                               │                          │
                                                                               ├─► CsvReader / Detector   └─► CsvValueParser / TransactionAmountCalculator
                                                                               ├─► TransactionRepository ─► JPA/Hibernate ─► PostgreSQL 16 (Flyway)
                                                                               └─► HoldingComputeService ─► AccountHoldingRepository ─► PostgreSQL 16

Unitário (*Test)                                                                                       [ real ]             mock
Integração Pipeline CSV (*IT)                                                    [ real ]              [ real ]             [ real ]               mock (HTTP externo)
Integração HTTP (*IT)   [ real ]      [ real ] + @Valid + Bucket4j   mock
Integração Serviço+BD (*IT)                                          [ real ]    [ real ]              [ real ]             [ real ] + Holdings    mock (HTTP) + [ PostgreSQL 16 ]
Integração Rollback (*IT)                                            [ real ]    [ real ]              [ real ]             [ real ] + Holdings(mock falha) + [ PostgreSQL 16 ]
```

| Nível / Fronteira | Arquivo `*IT` | Ferramentas | Requer Docker? | Casos |
|---|---|---|:---:|:---:|
| **Integração — Pipeline CSV** | [`backend/src/test/java/com/picsou/imports/TransactionRowMapperIntegrationIT.java`](../../backend/src/test/java/com/picsou/imports/TransactionRowMapperIntegrationIT.java) | JUnit 5 + `CsvReader`, `CsvDialectDetector`, `CsvValueParser`, `TransactionRowMapper`, `InstrumentFieldResolver` e `TransactionAmountCalculator` **reais** | Não | **6** |
| **Integração — Camada HTTP** | [`backend/src/test/java/com/picsou/controller/TransactionImportControllerIT.java`](../../backend/src/test/java/com/picsou/controller/TransactionImportControllerIT.java) | JUnit 5 + `@WebMvcTest` + `MockMvc` + Bean Validation (`@Valid`) + `GlobalExceptionHandler` + Bucket4j (`syncBuckets`) + `@MockitoBean` | Não | **9** |
| **Integração — Serviço + Banco** | [`backend/src/test/java/com/picsou/service/TransactionImportServiceIT.java`](../../backend/src/test/java/com/picsou/service/TransactionImportServiceIT.java) | JUnit 5 + `@DataJpaTest` + Testcontainers (**PostgreSQL 16**) + **Flyway** + `TransactionImportService`, `TransactionRowMapper`, `InstrumentFieldResolver` e `HoldingComputeService` **reais** | Sim | **7** |
| **Integração — Rollback Transacional** | [`backend/src/test/java/com/picsou/service/TransactionImportRollbackIT.java`](../../backend/src/test/java/com/picsou/service/TransactionImportRollbackIT.java) | Idem + `@Transactional(NOT_SUPPORTED)` + `@MockitoBean` (*mock que falha* em `HoldingComputeService`) | Sim | **2** |
| **Total Integração (`*IT`)** | **4 classes `*IT`** | **Maven Failsafe (`mvn verify`)** | — | **24** |

---

## 2. Decisões Arquiteturais

### D1. Separação por fronteiras de integração em vez de `@SpringBootTest` monolítico
Seguindo a mesma decisão da Vivian, o fluxo de importação CSV foi particionado em quatro fronteiras focadas:

- **Pipeline CSV ↔ `TransactionRowMapper` ↔ `InstrumentFieldResolver`** (`TransactionRowMapperIntegrationIT`): valida a integração imediata de `TransactionRowMapper` sem mocks internos — incluindo leitura RFC-4180 com aspas (`CsvReader`), detecção automática de delimitador/decimal/data (`CsvDialectDetector`), resolução real de ticker vs. ISIN (`InstrumentFieldResolver`) e cálculo de montante assinado (`TransactionAmountCalculator`). Apenas o cliente HTTP externo (`OpenFigiIsinConverter`) é simulado.
- **Controller ↔ Spring MVC** (`TransactionImportControllerIT`): valida binding `multipart/form-data`, negociação de `Content-Type` (415), desserialização JSON dos parâmetros entregues ao `TransactionRowMapper` (`ColumnMappingDto`, `CsvDialectDto`, `feesIncludedInAmount`, `sideValueMap`), Bean Validation `@Valid` (422 via `GlobalExceptionHandler`), códigos HTTP (200/201/400/404/415/422) e rate limiting real com Bucket4j (429).
- **Serviço + `TransactionRowMapper` ↔ JPA / Flyway / PostgreSQL 16** (`TransactionImportServiceIT`): valida o fluxo completo `preview` → `executeImport` contra o esquema real do PostgreSQL, incluindo persistência em `transaction` (`NUMERIC(20,8)`, `is_manual`, `tx_type`), recálculo automático de posições em `account_holding` (`HoldingComputeService`), tolerância a falhas por linha, vínculo `fileToken ↔ accountId` e escopo por `member_id`.
- **Rollback transacional real** (`TransactionImportRollbackIT`): isola o teste de atomicidade sem a transação externa do `@DataJpaTest`.

**Alternativa descartada:** um `@SpringBootTest` completo, que subiria servidor MCP, agendadores, clientes externos de corretoras e exigiria chave AES de criptografia, tornando o diagnóstico mais lento e opaco.

### D2. PostgreSQL 16 real via Testcontainers (e não H2)
As migrações Flyway do Picsou utilizam tipos enumerados nativos do PostgreSQL (`CREATE TYPE ... AS ENUM`), e a entidade `Account` mapeia `type` como `NAMED_ENUM` (`account_type`). O banco H2 não consegue criar esse esquema fielmente. Por isso, `TransactionImportServiceIT` e `TransactionImportRollbackIT` seguem o padrão de [`docs/conventions/testing.md`](../../docs/conventions/testing.md):

- `@AutoConfigureTestDatabase(replace = Replace.NONE)` + `@Testcontainers` com `postgres:16-alpine`;
- `@EnabledIf("dockerAvailable")`: pula automaticamente em máquinas sem Docker sem quebrar o build, e falha de forma explícita se `PICSOU_REQUIRE_DOCKER_TESTS=true`;
- `api.version=1.44` fixado no `pom.xml` e em bloco estático (compatibilidade com Docker Engine ≥ 25/28);
- `TestEntityManager.flush()` + `clear()` antes das asserções para ler diretamente do banco e não do cache L1 do Hibernate.

### D3. Slice Web (`@WebMvcTest`) sem filtros JWT e com Bucket4j real
Em `TransactionImportControllerIT`, os filtros de segurança (`JwtAuthenticationFilter`, `PersistentTokenAuthFilter`, `AccessKeyAuthFilter`, `SetupFilter`) são excluídos e `addFilters = false`, mantendo foco no contrato HTTP e em `GlobalExceptionHandler`. O bean `syncBuckets` é fornecido via `@TestConfiguration` (em vez de mockar o rate limiter), permitindo exercitar o limite real de **10 requisições/minuto por IP** do Bucket4j (`IH-09`). Como `@EnableJpaAuditing` está na classe principal `PicsouApplication`, `JpaMetamodelMappingContext` é simulado com `@MockitoBean`.

### D4. Massa de dados CSV declarada inline nos testes
Os conteúdos CSV (ISO/US e francês com `;`, vírgula decimal, `dd/MM/yyyy`, aspas RFC-4180, símbolos `€` e espaços NBSP) são declarados diretamente em blocos de texto Java (`"""..."""`) em cada caso de teste, tornando imediatamente audível a relação entre cada linha de entrada e os valores esperados no `TransactionRowMapper` e no PostgreSQL.

### D5. Rollback transacional sem transação do `@DataJpaTest` e com *mock que falha*
Como `@DataJpaTest` envolve cada teste em uma transação que sempre faz rollback ao final, `TransactionImportServiceIT` não conseguiria provar o `@Transactional` de `TransactionImportService.executeImport(...)`. Por isso, `TransactionImportRollbackIT` desativa a transação do teste (`@Transactional(propagation = Propagation.NOT_SUPPORTED)`), mantém reais o banco PostgreSQL, os repositórios, `TransactionImportService`, `TransactionRowMapper` e `InstrumentFieldResolver`, e substitui apenas `HoldingComputeService` por um `@MockitoBean` que falha após `transactionRepository.saveAll(toSave)`. O caso `RB-02` atua como controle negativo (sem falha, as 2 transações são persistidas), provando que o rollback em `RB-01` é real.

---

## 3. Catálogo de Casos de Teste

### 3.1 Integração do Pipeline CSV (`TransactionRowMapperIntegrationIT`) — 6 casos

| # | Caso de Teste | Fronteira / Componentes Reais Envolvidos | Resultado Esperado |
|---|---|---|---|
| **IC-01** | `IC01_csvIsoComTickerDireto_integraReaderDetectorMapperResolverECalculator` | `CsvReader` + `CsvDialectDetector` + `CsvValueParser` + `TransactionRowMapper` + `InstrumentFieldResolver` + `TransactionAmountCalculator` | Delimitador `,`, `DOT`, `yyyy-MM-dd`; ticker `"aapl"` normalizado para `"AAPL"`; nome com vírgula entre aspas preservado; `amount = -1507.00`; `OpenFigiIsinConverter` não chamado. |
| **IC-02** | `IC02_csvFrancesComDeteccaoAutomaticaEDerivacaoDePrecoComTaxasEmbutidas` | Idem em dialeto francês (`;`, `COMMA`, `dd/MM/yyyy`, `€`, NBSP) | Detecta `;`, `COMMA`, `dd/MM/yyyy`; deriva `pricePerUnit = 500.00000000` com `feesIncludedInAmount = true`; herda `nativeCurrency = "EUR"` de `Account`. |
| **IC-03** | `IC03_isinNoCsv_resolvidoViaInstrumentFieldResolverRealComPrecedenciaDoNomeDoUsuario` | `TransactionRowMapper` ↔ `InstrumentFieldResolver` real (ISIN `LU1681043599`) | OpenFIGI converte ISIN em `CW8.PA`; nome informado no CSV (`"ETF World PEA"`) prevalece sobre o nome retornado pelo OpenFIGI. |
| **IC-04** | `IC04_semColunaName_herdaNomeDoOpenFigiParaIsinETickerCanonicoParaTickerDireto` | `TransactionRowMapper` ↔ `InstrumentFieldResolver` real com `mapping.name() == null` | ISIN herda nome do OpenFIGI (`"Apple Inc."`); ticker direto sem nome gera `name = null` e `description = "MSFT"`. |
| **IC-05** | `IC05_tickerEmBrancoNoCsv_resolverRealRetornaNullEMapperLancaMissingTickerIsin` | `TransactionRowMapper` ↔ `InstrumentFieldResolver` real com célula em branco | `InstrumentFieldResolver.resolve("", ...)` retorna `null` e `TransactionRowMapper` lança `IllegalArgumentException("Missing ticker/ISIN")` sem chamar OpenFIGI. |
| **IC-06** | `IC06_loteMultilinhaComSideValueMapEErroIsoladoPorLinha` | Lote multilinha com `sideValueMap` (`COMPRA_EXT`/`VENDA_EXT`) | 2 linhas válidas mapeadas (`BUY -752.00`, `SELL 318.50`) e linha 3 com quantidade `0` capturada isoladamente (`Missing or non-positive quantity`). |

### 3.2 Integração HTTP (`TransactionImportControllerIT`) — 9 casos

| # | Caso de Teste | Entrada HTTP | Resultado Esperado |
|---|---|---|---|
| **IH-01** | `IH01_preview_multipartValido_retorna200EDelegaParaServico` | `POST .../preview` (`multipart/form-data`, parte `file`) | **200 OK** com `fileToken`, `totalRows`, `dialect`, `suggestedMapping`; delega `accountId`, `memberId` (de `UserContext`) e `MultipartFile`. |
| **IH-02** | `IH02_preview_contentTypeJson_retorna415SemChamarServico` | `POST .../preview` (`application/json`) | **415 Unsupported Media Type**; serviço não chamado. |
| **IH-03** | `IH03_preview_multipartSemParteFile_retorna400SemChamarServico` | `POST .../preview` multipart sem campo `file` | **400 Bad Request**; serviço não chamado. |
| **IH-04** | `IH04_preview_contaNaoElegivel_mapeiaIllegalArgumentPara400ComMensagem` | Serviço lança `IllegalArgumentException` | **400 Bad Request** com `$.detail` traduzido pelo `GlobalExceptionHandler`. |
| **IH-05** | `IH05_execute_jsonValido_retorna201EDesserializaParametrosDoTransactionRowMapper` | `POST .../import` JSON completo | **201 Created** com `imported`, `skipped`, `errors`; verifica desserialização exata de `ColumnMappingDto`, `CsvDialectDto`, `hasHeaderRow`, `feesIncludedInAmount` e `sideValueMap`. |
| **IH-06** | `IH06_execute_violacaoDeBeanValidation_retorna422SemChamarServico` | `POST .../import` com `fileToken` em branco e `mapping`/`dialect` nulos | **422 Unprocessable Entity** (`title = "Validation failed"`, mapa `$.errors`); serviço não chamado. |
| **IH-07** | `IH07_execute_contaInexistenteOuDeOutroMembro_retorna404` | Serviço lança `ResourceNotFoundException` | **404 Not Found**. |
| **IH-08** | `IH08_execute_jsonMalformado_retorna400SemChamarServico` | `POST .../import` com `{not json` | **400 Bad Request**; serviço não chamado. |
| **IH-09** | `IH09_rateLimitExcedido_retorna429NaDecimaPrimeiraRequisicao` | 11 chamadas seguidas de mesmo IP em `syncBuckets` | 10 primeiras → **200 OK**; 11ª → **429 Too Many Requests** com `$.detail = "Too many import requests. Please wait a moment."`. |

### 3.3 Integração Serviço + Persistência PostgreSQL (`TransactionImportServiceIT`) — 7 casos

| # | Caso de Teste | Verificação no PostgreSQL 16 (Flyway) |
|---|---|---|
| **IS-01** | `IS01_previewEExecuteImport_persisteTransacoesMapeadasERecalculaHoldingsNoPostgres` | `preview` → `executeImport` com BUY (ISIN `LU1681043599` → `CW8.PA`) + SELL: persiste 2 transações (`is_manual = true`, `-1010` e `+478`) e recalcula `account_holding` (`quantity = 6`, `average_buy_in = 101` com taxas no PMP). |
| **IS-02** | `IS02_csvComLinhasValidasEInvalidas_persisteApenasValidasEReportaErrosPorLinha` | CSV com 2 linhas válidas e 2 inválidas (linhas 3 e 4): `imported = 2`, `skipped = 2`, `errors` com `rowNumber` 1-based correto; 2 linhas gravadas no PostgreSQL e `account_holding` (`AAPL`, `qty = 8`) coerente. |
| **IS-03** | `IS03_dialetoFrancesComPrecoDerivadoESideValueMap_persisteComPrecisaoOitoCasas` | Dialeto francês (`;`, `COMMA`, `dd/MM/yyyy`), `feesIncludedInAmount = true`, `sideValueMap`: persiste `price_per_unit = 33.33333333` (`NUMERIC(20,8)`), `fees = 1.00`, `native_currency = EUR`. |
| **IS-04** | `IS04_vinculoTokenContaEEscopoPorMembro_bloqueiaReplayEContaAlheia` | Replay do `fileToken` da conta PEA na conta CTO → `Preview does not belong to this account`; tentativa na conta de outro membro → `ResourceNotFoundException`; nenhuma linha gravada. |
| **IS-05** | `IS05_contaNaoInvestimentoOuSincronizada_eRecusadaNoPreview` | Conta `CHECKING` e conta `PEA` sincronizada (`isManual = false`) rejeitadas no `preview` com `IllegalArgumentException`. |
| **IS-06** | `IS06_fileTokenDeUsoUnico_segundaExecucaoFalhaSemDuplicarTransacoes` | 2ª chamada com o mesmo `fileToken` lança `Preview expired or invalid`; permanece apenas 1 transação no banco. |
| **IS-07** | `IS07_todasAsLinhasInvalidas_naoPersisteNadaENaoCriaHoldings` | Todas as linhas rejeitadas pelo `TransactionRowMapper` → `imported = 0`, `skipped = 2`, `transaction` e `account_holding` vazios. |

### 3.4 Integração de Rollback Transacional (`TransactionImportRollbackIT`) — 2 casos

| # | Caso de Teste | Verificação no PostgreSQL 16 (sem transação externa) |
|---|---|---|
| **RB-01** | `RB01_falhaNoRecalculoDeHoldings_desfazTransacoesJaGravadasEMantemToken` | `HoldingComputeService.recomputeHoldings` lança `IllegalStateException` após `saveAll`: rollback real desfaz as 2 transações no PostgreSQL (`findByAccountIdOrderByDateDesc` vazio). |
| **RB-02** | `RB02_semFalha_persisteAsDuasTransacoes_controleNegativo` | Controle negativo sem falha: as 2 transações mapeadas por `TransactionRowMapper` permanecem efetivamente gravadas no banco. |

---

## 4. Como Executar

As classes com sufixo **`*IT`** são executadas pelo `maven-failsafe-plugin` na fase `verify` (enquanto `*Test` rodam no `surefire` na fase `test`, conforme o [ADR de testes de integração](../../docs/decisions/2026-12-04-integration-tests-failsafe-verify.md)):

```bash
cd backend

# Executar os unitários de TransactionRowMapper + todas as 4 suítes de integração (*IT)
mvn verify \
  -Dtest=TransactionRowMapperTest,TransactionRowMapperFunctionalTest \
  -Dit.test=TransactionRowMapperIntegrationIT,TransactionImportControllerIT,TransactionImportServiceIT,TransactionImportRollbackIT

# Executar apenas uma classe de integração específica (exemplo: camada HTTP)
mvn verify -DskipUnitTests -Dit.test=TransactionImportControllerIT
```

> **Requisito de Docker:** `TransactionRowMapperIntegrationIT` e `TransactionImportControllerIT` rodam sem Docker. `TransactionImportServiceIT` e `TransactionImportRollbackIT` sobem um contêiner efêmero `postgres:16-alpine` via Testcontainers (se o Docker não estiver ativo, são pulados automaticamente pela condição `@EnabledIf("dockerAvailable")`).

---

## 5. Resultados da Execução

Execução realizada em **06/12/2026** com Java 21 (Temurin 21.0.1), Maven 3.10.0 e Docker Desktop ativo (PostgreSQL 16 via Testcontainers). Log completo em [`log_terminal_integracao_trab2.txt`](log_terminal_integracao_trab2.txt).

| Suíte (`*IT`) | Fronteira | Testes | Falhas / Erros / Pulados | Tempo | Status |
|---|---|:---:|:---:|:---:|:---:|
| `TransactionRowMapperIntegrationIT` | Pipeline CSV + `TransactionRowMapper` + `InstrumentFieldResolver` | 6 | 0 / 0 / 0 | 2,37 s | **Passou** |
| `TransactionImportControllerIT` | Spring MVC + `@Valid` + `GlobalExceptionHandler` + Bucket4j | 9 | 0 / 0 / 0 | 7,10 s | **Passou** |
| `TransactionImportServiceIT` | Serviço + `TransactionRowMapper` + `HoldingComputeService` + PostgreSQL 16 (Flyway) | 7 | 0 / 0 / 0 | 7,86 s | **Passou** |
| `TransactionImportRollbackIT` | Atomicidade `@Transactional` + PostgreSQL 16 | 2 | 0 / 0 / 0 | 17,10 s | **Passou** |
| **Total Integração (Failsafe)** | **4 classes `*IT`** | **24** | **0 / 0 / 0** | — | **BUILD SUCCESS** |
