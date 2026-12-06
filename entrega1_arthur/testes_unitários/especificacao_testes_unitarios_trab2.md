# Especificação de Testes Unitários (Trabalho 2): `TransactionRowMapper`

**Disciplina:** Qualidade de Software (COS482) — UFRJ 2026.2  
**Autor:** Arthur Monteiro Senra  
**Classe sob teste:** [`TransactionRowMapper.java`](../../backend/src/main/java/com/picsou/imports/TransactionRowMapper.java) (`picsou-backend`, $WMC = 39$ / $V(G)_{\text{resolveSide}} = 15$)  
**Suítes de teste:**
- [`TransactionRowMapperTest.java`](../../backend/src/test/java/com/picsou/imports/TransactionRowMapperTest.java) *(Entrega 1 — caminhos básicos de McCabe, reforçada no Trabalho 2)*
- [`TransactionRowMapperFunctionalTest.java`](../../backend/src/test/java/com/picsou/imports/TransactionRowMapperFunctionalTest.java) *(Trabalho 2 — Mockito avançado, técnica funcional, valores-limite, tabelas de decisão e mutação)*

---

## 1. Visão Geral das Mudanças (Entrega 1 → Trabalho 2)

Na Entrega 1 (documentada em [`especificacao_testes_unitarios.md`](especificacao_testes_unitarios.md)), a suíte contava com 39 testes unitários projetados a partir da complexidade ciclomática de McCabe ($WMC = 39$). No Trabalho 2, a suíte foi aprimorada e ampliada de forma sistemática utilizando **isolamento de dependências com Mockito** e **três técnicas complementares de projeto de teste**:

1. **Técnica Funcional (Caixa-Preta):** particionamento em classes de equivalência (entrada e saída), análise de valor-limite e tabelas de decisão a partir da especificação do importador CSV ([`docs/features/csv-transaction-import.md`](../../docs/features/csv-transaction-import.md)).
2. **Técnica Estrutural (Caixa-Branca — Critério Todas-Arestas):** medição empírica via **JaCoCo 0.8.12** (coluna *Branches*), visando cobertura mínima de 80% — atingindo **100%**.
3. **Técnica Baseada em Defeitos (Teste de Mutação):** avaliação empírica via **PIT (`pitest-maven:1.30.2`)** com conjunto de mutadores `DEFAULTS`, visando escore mínimo de 80% — atingindo **100%**.

### Quadro Comparativo: Antes (Entrega 1) vs. Depois (Trabalho 2)

| Dimensão / Métrica | Meta Trabalho 2 | Entrega 1 (Baseline) | Trabalho 2 (Final) | Evolução |
|---|:---:|:---:|:---:|:---:|
| **Execuções de Teste Unitário (JUnit 5)** | — | 39 | **95** *(39 + 56)* | +56 execuções |
| **JaCoCo — Ramos / Todas-Arestas (*Branches*)** | ≥ 80% | 61 / 62 (98,4%) | **62 / 62 (100,0%)** | +1 ramo (`L62: currency == null`) |
| **JaCoCo — Linhas (*Lines*)** | — | 73 / 73 (100,0%) | **73 / 73 (100,0%)** | Mantido em 100% |
| **JaCoCo — Instruções (*Instructions*)** | — | 342 / 342 (100,0%) | **342 / 342 (100,0%)** | Mantido em 100% |
| **JaCoCo — Complexidade (*Complexity*)** | — | 36 / 37 (97,3%) | **37 / 37 (100,0%)** | +1 caminho coberto |
| **PIT — Escore de Mutação (*Mutation Coverage*)** | ≥ 80% | 40 / 47 (85%) | **47 / 47 (100%)** | +7 mutantes mortos (+15 p.p.) |
| **PIT — Força dos Testes (*Test Strength*)** | ≥ 80% | 85% | **100%** | +15 p.p. |
| **PIT — Mutantes Sobreviventes** | — | 7 (todos não equivalentes) | **0** | −7 sobreviventes |

---

## 2. Isolamento de Dependências via Mockito e Melhorias Estruturais

A classe `TransactionRowMapper` possui uma dependência injetada pelo Spring (`InstrumentFieldResolver`, que por sua vez integra com o conversor externo `OpenFigiIsinConverter`) e recebe a entidade `Account` como contexto da conta-alvo. Os utilitários estáticos (`CsvValueParser` e `TransactionAmountCalculator`) são funções puras sem I/O ou estado.

### 2.1 Melhorias aplicadas em `TransactionRowMapperTest.java` (Suíte da Entrega 1)

Os 39 casos de caminhos básicos originais foram preservados com seus nomes e `@DisplayName`s (mantendo total rastreabilidade com `especificacao_testes_unitarios.md`), recebendo os seguintes aprimoramentos:

- **Conformidade com as convenções do projeto ([`docs/conventions/testing.md`](../../docs/conventions/testing.md)):** migração das asserções JUnit (`assertEquals`/`assertThrows`) para **AssertJ** (`assertThat`, `isEqualByComparingTo`, `assertThatThrownBy`) e uso de `Account.builder()` em vez de instanciação manual.
- **Fortalecimento de asserções (Modelo RIP — *Reachability, Infection, Propagation*):** na Entrega 1, nenhum teste verificava `tx.getAccount()`, `tx.getDescription()`, `tx.getAmount()`, `tx.getTicker()`, `tx.getName()` nem `tx.isManual()`. Agora `test01` e os demais testes validam integralmente o objeto `Transaction` retornado, incluindo o montante assinado calculado por `TransactionAmountCalculator`.
- **Verificação de causa e ausência de interações:** `test38` passou a validar `hasCauseInstanceOf(DateTimeParseException.class)`, e os cenários de erro antecipado (`test02`–`test05`, `test07`, `test23`–`test24`, `test26`–`test27`) passaram a validar `verifyNoInteractions(instrumentFieldResolver)`.
- **Stubbing mais seguro:** substituição de `anyString()` por `any()` em `mockResolvedInstrument()`, evitando falsas falhas quando a coluna `name` não está mapeada (`null`).

### 2.2 Novos Cenários de Isolamento em `TransactionRowMapperFunctionalTest$IsolamentoComMockito`

| Teste | Recurso Mockito Utilizado | Comportamento Isolado e Validado |
|---|---|---|
| `V21_map_entregaTickerENomeAparadosAoResolverESemInteracoesExtras` | `ArgumentCaptor<String>`, `verify`, `verifyNoMoreInteractions` | Comprova que `tickerOrIsin` e `name` chegam aparados (`trim`) ao `InstrumentFieldResolver` e que nenhuma outra chamada ocorre após o mapeamento. |
| `V22_colunaNameNaoMapeada_passaNullExatoParaResolver` | `verify(resolver).resolve("AAPL", null)`, `verifyNoMoreInteractions` | Garante que quando `mapping.name() == null`, `cell()` retorna estritamente `null` (e não `""`) — **matou o mutante L144 do PIT**. |
| `I18_S9_resolverQueFalha_propagaRuntimeExceptionSemMascarar` | `when(...).thenThrow(...)` (*mock que falha*) | Simula falha inesperada do resolvedor (ex.: timeout do OpenFIGI) e garante que a `RuntimeException` é propagada intacta ao chamador. |
| `V18_S5_moedaExplicitaNaLinha_naoConsultaMoedaDaConta` | `mock(Account.class)`, `verify(account, never()).getCurrency()` | Comprova que, quando a linha CSV informa moeda explícita (`"USD"`), a conta-alvo não tem `getCurrency()` invocado. |
| `V20_S5_colunaMoedaNaoMapeada_currencyNull_consultaMoedaDaConta` | `mock(Account.class)`, `when(account.getCurrency())`, `verify` | Comprova que, quando `mapping.currency() == null`, `currency == null` aciona o fallback para `account.getCurrency()` — **fechou a última aresta faltante no JaCoCo (L62)**. |
| `I14_precoUnitarioMalformado_falhaAntesDeConsultarResolver` | `verifyNoInteractions(instrumentFieldResolver)` | Garante que erro de parsing em `unitPrice` interrompe o fluxo antes de invocar o resolvedor externo. |

---

## 3. Técnica Funcional (Caixa-Preta)

**Referência:** Delamaro, Maldonado & Jino (cap. 2) / Aula 18 — Teste Funcional, seguindo a mesma estrutura de [`Vivian - Documentação Testes/TECNICA_FUNCIONAL.md`](../../Vivian%20-%20Documenta%C3%A7%C3%A3o%20Testes/TECNICA_FUNCIONAL.md).

Os casos foram projetados a partir da especificação usando três critérios:
1. **Particionamento em classes de equivalência** (domínio de entrada e domínio de saída), acumulando classes válidas e isolando cada classe inválida para evitar mascaramento;
2. **Análise de valor-limite** (fronteira, valor imediatamente abaixo e imediatamente acima);
3. **Tabelas de decisão** para os dois subproblemas combinatórios da classe (`resolveSide` e `resolvePrice` + `signedAmount`).

### 3.1 Especificação de Referência (Requisitos Funcionais)

Fontes: [`docs/features/csv-transaction-import.md`](../../docs/features/csv-transaction-import.md) e contrato documentado em `TransactionRowMapper`.

| ID | Requisito Funcional |
|---|---|
| **RF-01** | Mapear uma linha CSV crua em uma `Transaction` manual (`isManual = true`) de `BUY` ou `SELL`, vinculada à `Account` alvo, segundo `ColumnMappingDto` e `CsvDialect`. |
| **RF-02** | Inferir o lado (`BUY`/`SELL`) por precedência: (1) `sideValueMap` (case-insensitive), (2) heurística léxica (`s`/`vent`/`sell`/`sale` → `SELL`; `b`/`ach`/`buy` → `BUY`), (3) sinal de `amount` (`< 0` → `BUY`; `≥ 0` → `SELL`); se indeterminável, lançar `IllegalArgumentException("Cannot determine BUY/SELL")`. |
| **RF-03** | Validar campos obrigatórios e domínios: `date` presente e compatível com `CsvDialect`; `quantity` presente e `> 0`; `fees` ausente (assume `0`) ou `≥ 0`; `unitPrice` `≥ 0`. |
| **RF-04** | Usar `unitPrice` explícito quando presente; caso contrário, derivar `|amount| / quantity` (escala 8, `HALF_UP`), ajustando o bruto pelas taxas quando `feesIncludedInAmount = true` (`BUY`: `|amount| - fees`; `SELL`: `|amount| + fees`). |
| **RF-05** | Usar `currency` da linha quando não vazia; caso contrário (`null` ou em branco), herdar `account.getCurrency()`. |
| **RF-06** | Resolver ticker/ISIN e nome via `InstrumentFieldResolver`; se o retorno for `null`, lançar `IllegalArgumentException("Missing ticker/ISIN")`. |
| **RF-07** | Assinar o montante final via `TransactionAmountCalculator`: `BUY = -(qty * price + fees)` e `SELL = +(qty * price - fees)`. |
| **RF-08** | Proteger o acesso a células (`null`, índice negativo ou fora dos limites) sem `IndexOutOfBoundsException`/`NullPointerException`, reportando erros por linha com `IllegalArgumentException`. |

### 3.2 Classes de Equivalência — Domínio de Entrada

Convenção: **V** = classe válida, **I** = classe inválida.

| Condição / Campo | Classes Válidas | Classes Inválidas |
|---|---|---|
| **Operação (`side`) e `sideValueMap`** | **V1** match em `sideValueMap` (case-insensitive, com trim/caixa no valor) · **V2** `sideValueMap` nulo, vazio ou sem match (cai na heurística) · **V3** token SELL (`s`/`S`, `vent`, `sell`, `sale`) · **V4** token BUY (`b`/`B`, `ach`, `buy`) · **V5** `sideCell` ausente/desconhecido + `amount < 0` → `BUY` · **V6** `sideCell` ausente/desconhecido + `amount ≥ 0` → `SELL` | **I1** `sideCell` ausente/desconhecido + `amount` ausente · **I2** `sideValueMap` mapeia para valor fora do enum `TransactionType` · **I3** `amount` malformado no fallback de `resolveSide` |
| **Data (`date`) e `CsvDialect`** | **V7** dialeto ISO/DOT (`yyyy-MM-dd`, `.`) · **V8** dialeto francês/COMMA (`dd/MM/yyyy`, `,`, separador de milhar espaço/NBSP, símbolo `€`, sinal `+`) | **I4** data ausente (`""`/`null`/não mapeada) · **I5** formato incompatível com o dialeto · **I6** data impossível no calendário (`2024-02-30`, `2023-02-29`, `2024-04-31`)* |
| **Quantidade (`quantity`)** | **V9** numérico positivo (`> 0`, inteiro ou fracionário) | **I7** ausente · **I8** zero (`0`) · **I9** negativo (`< 0`) · **I10** texto não numérico |
| **Taxas (`fees`)** | **V10** positivo (`> 0`) · **V11** zero (`0`) · **V12** ausente (`""`/`null` → assume `0`) | **I11** negativo (`< 0`) · **I12** texto não numérico |
| **Preço (`unitPrice`) e derivação por `amount`** | **V13** `unitPrice` explícito positivo · **V14** `unitPrice` explícito zero (`0`) · **V15** derivado de `amount` com `feesIncluded = false` · **V16** derivado de `amount` com `feesIncluded = true` (`BUY`) · **V17** derivado de `amount` com `feesIncluded = true` (`SELL`) | **I13** `unitPrice` negativo (`< 0`) · **I14** `unitPrice` malformado · **I15** `unitPrice` ausente e `amount` ausente · **I16** `unitPrice` ausente e `amount` malformado |
| **Moeda (`currency`)** | **V18** texto não vazio (`"USD"`) · **V19** em branco (`""`/`"   "`) → herda conta · **V20** `null` (coluna não mapeada ou elemento `null`) → herda conta | — |
| **Instrumento (`tickerOrIsin`, `name`)** | **V21** resolvido com `name` preenchido · **V22** resolvido com `name == null` (coluna não mapeada) | **I17** `InstrumentFieldResolver` retorna `null` · **I18** `InstrumentFieldResolver` lança `RuntimeException` |
| **Acesso à célula (`cell`)** | **V23** índice válido (`0 ≤ index < size`) com texto (aparado) · **V24** índice `null`, `< 0`, `≥ size` ou elemento `null` → retorna `null` com segurança | — |

*\*Nota sobre **I6** (comportamento observado e aceito):* assim como identificado na importação Finary da Vivian, `DateTimeFormatter.ofPattern(...)` opera por padrão com `ResolverStyle.SMART`, ajustando datas impossíveis para o último dia válido do mês (`2024-02-30 → 2024-02-29`). O comportamento foi fixado no teste ativo `L6_dataImpossivel_comportamentoAtualSmart_ajustaParaUltimoDiaDoMes`.

### 3.3 Classes de Equivalência — Domínio de Saída

| Saída | Classes |
|---|---|
| **Transação de `BUY`** | **S1** `Transaction` com `txType = BUY`, `amount = -(qty * price + fees)` negativo, `isManual = true`, `account`, `ticker`, `name`, `description` coerentes |
| **Transação de `SELL`** | **S2** `txType = SELL` com `amount = +(qty * price - fees) > 0` · **S3** `txType = SELL` com `amount ≤ 0` quando `fees ≥ qty * price` |
| **Preço unitário derivado** | **S4** divisão não exata arredondada em 8 casas decimais (`RoundingMode.HALF_UP`) |
| **Moeda nativa (`nativeCurrency`)** | **S5** moeda explícita da linha vs. moeda herdada de `account.getCurrency()` |
| **Caso de borda de derivação** | **S6** `BUY` com `feesIncludedInAmount = true` e `fees > |amount|` produz `pricePerUnit` derivado negativo *(comportamento atual fixado em teste ativo — ver seção 3.7)* |
| **Exceções** | **S7** `IllegalArgumentException` de regra de negócio (sem causa) · **S8** `IllegalArgumentException` de parsing com causa (`NumberFormatException` ou `DateTimeParseException`) · **S9** `RuntimeException` propagada de `InstrumentFieldResolver` |

### 3.4 Análise de Valor-Limite (AVL)

| ID | Fronteira | Logo abaixo | Limite | Logo acima | Justificativa |
|---|---|---|---|---|---|
| **L1** | `quantity` (`> 0`) | `-0.00000001` (inválido) | `0` (inválido) | `0.00000001` (válido) | Condição `quantity.signum() <= 0`; suporta frações de cripto/ETF em 8 casas |
| **L2** | `fees` (`≥ 0`) | `-0.01` (inválido) | `0` (válido) | `0.01` (válido) | Condição `fees.signum() < 0` |
| **L3** | `unitPrice` (`≥ 0`) | `-0.01` (inválido) | `0` (válido) | `0.01` (válido) | Condição `price.signum() < 0`; `0` válido (bonificação/split) — **mata mutante L124** |
| **L4** | `amount` na inferência de `side` (`< 0`) | `-0.01` (`BUY`) | `0` (`SELL`) | `0.01` (`SELL`) | Condição `amount.signum() < 0` — **mata mutante L114** |
| **L5** | Índice em `cell(row, index)` | `-1` (`null`) · `size - 1` (válido) | `0` (válido) · `size` (`null`) | `size + 1` (`null`) | Condição `index < 0 \|\| index >= row.size()` — `index == size` **mata mutante L143** |
| **L6** | Calendário em `date` | `2024-02-28`, `2023-02-28` | `2024-02-29` (bissexto), `2024-12-31` | `2024-02-30`, `2023-02-29`, `2025-01-01` | Bordas de fevereiro e virada de ano |
| **L7** | Arredondamento `divide(..., 8, HALF_UP)` | `100 / 3 = 33.33333333` (`< 0,5`) | `1 / 200000000 = 0.00000001` (`= 0,5` exato) | `200 / 3 = 66.66666667` (`> 0,5`) | Comprova precisão de 8 casas e desempate `HALF_UP` |

### 3.5 Tabelas de Decisão

#### Tabela A — Resolução de Operação (`resolveSide`)
Condições: **C1** `sideCell` preenchido; **C2** chave em `sideValueMap`; **C3** token léxico reconhecido; **C4** `amount`.

| Regra | C1 | C2 | C3 | C4 | Ação Esperada |
|---|---|---|---|---|---|
| **RS1** | S | Match válido | – | Qualquer | Retorna `TransactionType.valueOf(val.trim().toUpperCase())` (prevalece sobre heurística e `amount`) |
| **RS2** | S | Nulo / sem match | SELL (`s`, `vent`, `sell`, `sale`) | Qualquer (inclusive ausente) | Retorna `TransactionType.SELL` |
| **RS3** | S | Nulo / sem match | BUY (`b`, `ach`, `buy`) | Qualquer (inclusive ausente) | Retorna `TransactionType.BUY` |
| **RS4** | N ou desconhecido | Sem match | Nenhum | `< 0` | Retorna `TransactionType.BUY` |
| **RS5** | N ou desconhecido | Sem match | Nenhum | `≥ 0` (incl. `0`) | Retorna `TransactionType.SELL` |
| **RS6** | N ou desconhecido | Sem match | Nenhum | Ausente (`null`) | Lança `IllegalArgumentException("Cannot determine BUY/SELL")` |
| **RS7** | S | Match com valor inválido | – | Qualquer | Lança `IllegalArgumentException` (via `TransactionType.valueOf`) |

#### Tabela B — Resolução de Preço e Montante (`resolvePrice` + `signedAmount`)
Condições: **C1** `unitPrice`; **C2** `amount`; **C3** `feesIncludedInAmount`; **C4** `side`.

| Regra | C1 | C2 | C3 | C4 | Ação Esperada |
|---|---|---|---|---|---|
| **RP1** | `≥ 0` | Qualquer | `true`/`false` | `BUY`/`SELL` | Retorna `unitPrice` explícito (ignora `amount` e `feesIncludedInAmount`) |
| **RP2** | `< 0` | Qualquer | – | – | Lança `IllegalArgumentException("Unit price cannot be negative")` |
| **RP3** | Ausente | Ausente | – | – | Lança `IllegalArgumentException("Missing unit price (or amount)")` |
| **RP4** | Ausente | Presente | `false` | `BUY`/`SELL` | `price = \|amount\| / qty` (8 casas, `HALF_UP`) |
| **RP5** | Ausente | Presente | `true` | `BUY` (`fees ≤ \|amount\|`) | `price = (\|amount\| - fees) / qty` (8 casas, `HALF_UP`) |
| **RP6** | Ausente | Presente | `true` | `SELL` | `price = (\|amount\| + fees) / qty` (8 casas, `HALF_UP`) |
| **RP7** | Ausente | Presente | `true` | `BUY` (`fees > \|amount\|`) | Comportamento atual observado: `price = (\|amount\| - fees) / qty < 0` (fixado em teste ativo) |

### 3.6 Matriz de Rastreabilidade e Cobertura Funcional

Abreviações: **U** = `TransactionRowMapperTest` (Entrega 1 reforçada); **UF** = `TransactionRowMapperFunctionalTest` (Trabalho 2).

| Classe / Limite / Regra | Teste(s) Associado(s) | Situação |
|---|---|---|
| **V1, RS1** | U `test10`, UF `RS1_sideValueMap_caseInsensitiveESemMascaramento…`, UF `RS1_sideValueMap_sobrescreveHeuristicaLexicaOposta` | ✅ |
| **V2** | U `test01`, U `test11`, UF `RS2_*`, UF `RS3_*` (mapa vazio) | ✅ |
| **V3, RS2** | U `test12`–`test15`, UF `RS2_tokensDeSellSemAmount_resolvemSellSemMascaramento` (6 variantes) | ✅ |
| **V4, RS3** | U `test16`–`test18`, UF `RS3_tokensDeBuySemAmount_resolvemBuySemMascaramento` (5 variantes) | ✅ |
| **V5, RS4** | U `test19`, U `test21`, UF `L4_inferenciaDeSidePeloSinalDeAmountEmTornoDeZero` (`-0.01`), UF `RS4_RS5_palavrasIniciadasComSOuB…` | ✅ |
| **V6, RS5** | U `test20`, U `test22`, UF `L4_inferenciaDeSidePeloSinalDeAmountEmTornoDeZero` (`0`, `0.01`), UF `RS4_RS5_palavrasIniciadasComSOuB…` | ✅ |
| **I1, RS6** | U `test23`, U `test24` | ✅ |
| **I2, RS7** | UF `RS7_sideValueMap_valorDesconhecidoNoEnum_lancaIllegalArgumentException` | ✅ |
| **I3** | UF `I3_S8_amountMalformadoNoFallbackDeSide_lancaIllegalArgumentComCausa` | ✅ |
| **V7, L6** | U `test01`, U `test39`, UF `L6_datasValidasNaFronteiraDoCalendario_saoAceitas` | ✅ |
| **V8** | UF `V8_S1_dialetoFrancesComVirgulaSeparadorDeMilharESimboloEuro_mapeiaCorretamente` | ✅ |
| **I4, I5** | U `test02`, U `test31`, U `test32`, U `test34`, U `test38` | ✅ |
| **I6, L6** | UF `L6_dataImpossivel_comportamentoAtualSmart_ajustaParaUltimoDiaDoMes` | ✅ *(comportamento aceito)* |
| **V9, I7–I10, L1** | U `test01`, U `test03`–`test05`, U `test36`, U `test37`, UF `L1_quantidadeNaoPositivaNaFronteiraDeZero_lancaExcecao`, UF `L1_quantidadeMinimaFracionariaPositiva_eAceita` | ✅ |
| **V10–V12, I11, I12, L2** | U `test01`, U `test06`, U `test07`, UF `L2_taxaLogoAbaixoDeZero_lancaExcecao`, UF `L2_taxaNoLimiteEAcimaDeZero_eAceita`, UF `I12_S8_feesMalformado_lancaIllegalArgumentComCausa` | ✅ |
| **V13, V14, I13, I14, L3, RP1, RP2** | U `test25`, U `test26`, UF `L3_precoUnitarioLogoAbaixoDeZero_lancaExcecao`, UF `L3_precoUnitarioZeroEPositivo_eAceito`, UF `I14_precoUnitarioMalformado_falhaAntesDeConsultarResolver`, UF `RP1_precoExplicitoPresente_ignoraAmountETaxasEmbutidasNaDerivacao` | ✅ |
| **V15–V17, I15, I16, L7, RP3–RP7** | U `test27`–`test30`, UF `I16_S8_amountMalformadoNaDerivacaoDePreco_lancaIllegalArgumentComCausa`, UF `L7_S4_precoDerivadoComDivisaoNaoExata_arredondaEmOitoCasasHalfUp`, UF `RP7_S6_buyComFeesIncludedETaxasMaioresQueMontante_geraPrecoUnitarioDerivadoNegativo` | ✅ |
| **V18–V20, S5** | U `test01`, U `test08`, UF `V18_S5_moedaExplicitaNaLinha_naoConsultaMoedaDaConta`, UF `V20_S5_colunaMoedaNaoMapeada_currencyNull_consultaMoedaDaConta`, UF `V20_celulaMoedaNulaNaLista_herdaMoedaDaConta` | ✅ |
| **V21, V22, I17, I18, S9** | U `test01`, U `test09`, UF `V21_map_entregaTickerENomeAparadosAoResolverESemInteracoesExtras`, UF `V22_colunaNameNaoMapeada_passaNullExatoParaResolver`, UF `I18_S9_resolverQueFalha_propagaRuntimeExceptionSemMascarar` | ✅ |
| **V23, V24, L5** | U `test31`–`test35`, UF `L5_indiceExatamenteIgualAoTamanhoDaLista_retornaNullSemIndexOutOfBounds` | ✅ |
| **S1–S4, S6–S8** | U `test01`, U `test28`–`test30`, U `test36`, U `test38`, UF `V8_S1_*`, UF `S2_*`, UF `S3_*`, UF `L7_S4_*`, UF `RP7_S6_*`, UF `I3/I12/I14/I16_S8_*` | ✅ |

**Resumo da Cobertura Funcional:**
- Classes de equivalência de entrada: **42 / 42 (100%)** *(24 válidas + 18 inválidas)*
- Classes de equivalência de saída: **9 / 9 (100%)**
- Fronteiras de valor-limite: **7 / 7 (100%)**
- Regras das tabelas de decisão: **14 / 14 (100%)** *(7 de `resolveSide` + 7 de `resolvePrice`)*

### 3.7 Observações de Borda Reveladas pela Técnica Funcional

1. **Derivação de preço negativo (`RP7 / S6`):** quando `side == BUY`, `unitPrice` está ausente, `feesIncludedInAmount = true` e `fees > |amount|` (ex.: `amount = -10.00`, `fees = 15.00`), `resolvePrice` calcula `gross = 10 - 15 = -5` e retorna `pricePerUnit = -0.50000000`, sem aplicar a guarda `Unit price cannot be negative` que existe para `unitPrice` explícito (linha 124). O comportamento atual está fixado no teste ativo `RP7_S6_buyComFeesIncludedETaxasMaioresQueMontante_geraPrecoUnitarioDerivadoNegativo` para rastreabilidade de regressão.
2. **Datas impossíveis com `ResolverStyle.SMART` (`I6 / L6`):** datas como `2024-02-30` e `2023-02-29` não lançam `DateTimeParseException`, sendo ajustadas pelo `DateTimeFormatter` padrão para `2024-02-29` e `2023-02-28`, respectivamente. O comportamento está fixado em `L6_dataImpossivel_comportamentoAtualSmart_ajustaParaUltimoDiaDoMes`.

---

## 4. Técnica Estrutural (Critério Todas-Arestas — JaCoCo)

A cobertura estrutural foi aferida pelo **JaCoCo 0.8.12**, já configurado no [`backend/pom.xml`](../../backend/pom.xml). No relatório do JaCoCo, o critério **todas-arestas** corresponde diretamente à métrica **Branches**.

### Comando Executado

```bash
cd backend
mvn test -Dtest=TransactionRowMapperTest,TransactionRowMapperFunctionalTest
# Relatório HTML: backend/target/site/jacoco/com.picsou.imports/TransactionRowMapper.html
# Dados brutos:   backend/target/site/jacoco/jacoco.csv e jacoco.xml
```

### Análise do Ramo Ausente no Baseline

Na execução baseline (apenas os 39 testes da Entrega 1), o JaCoCo apontou **61 / 62 branches (98,4%)**, com **1 ramo não coberto na linha 62**:

```java
String currency = cell(row, mapping.currency());
if (currency == null || currency.isBlank()) { // L62: currency == null era sempre false na Entrega 1
    currency = account.getCurrency();
}
```

O `test08` da Entrega 1 passava `"   "`, que `cell()` aparava para `""` (string vazia, não `null`), exercitando apenas `currency.isBlank() == true`. No Trabalho 2, os testes `V20_S5_colunaMoedaNaoMapeada_currencyNull_consultaMoedaDaConta` (`mapping.currency() == null`) e `V20_celulaMoedaNulaNaLista_herdaMoedaDaConta` (elemento `null` na lista) passaram a exercitar `currency == null == true`, fechando **100% das arestas**.

### Resultados Oficiais JaCoCo por Método (Trabalho 2)

| Método | Linhas | Ramos / Todas-Arestas (*Branches*) | Instruções | Complexidade (JaCoCo)* | Taxa |
|---|:---:|:---:|:---:|:---:|:---:|
| `map(...)` | 35 / 35 | 16 / 16 | 144 / 144 | 9 / 9 | **100,0%** |
| `resolveSide(...)` | 16 / 16 | 28 / 28 | 89 / 89 | 15 / 15 | **100,0%** |
| `resolvePrice(...)` | 12 / 12 | 10 / 10 | 57 / 57 | 6 / 6 | **100,0%** |
| `cell(...)` | 4 / 4 | 8 / 8 | 25 / 25 | 5 / 5 | **100,0%** |
| `parseDecimal(...)` | 3 / 3 | — *(0)* | 14 / 14 | 1 / 1 | **100,0%** |
| `parseDate(...)` | 3 / 3 | — *(0)* | 13 / 13 | 1 / 1 | **100,0%** |
| **Total `TransactionRowMapper`** | **73 / 73 (100%)** | **62 / 62 (100%)** | **342 / 342 (100%)** | **37 / 37 (100%)** | **100,0%** |

*\*Nota técnica:* o JaCoCo não contabiliza cláusulas `catch` como ramificações condicionais no cálculo de complexidade do bytecode (`parseDecimal` e `parseDate` somam 1 cada), resultando em complexidade 37 no JaCoCo frente a $WMC = 39$ no modelo teórico de McCabe da Entrega 1 (que inclui os 2 `catch`). Ambos os blocos `catch` são integralmente cobertos (100% de linhas e instruções).

---

## 5. Técnica Baseada em Defeitos (Teste de Mutação — PIT)

A técnica baseada em defeitos foi aplicada com o **PIT (`pitest-maven:1.30.2` + `pitest-junit5-plugin:1.2.3`)**, utilizando o perfil `DEFAULTS` configurado no [`backend/pom.xml`](../../backend/pom.xml).

### Comando Executado

```bash
cd backend
rm -rf target/pit-reports
mvn test-compile org.pitest:pitest-maven:mutationCoverage \
  -DtargetClasses=com.picsou.imports.TransactionRowMapper \
  "-DtargetTests=com.picsou.imports.TransactionRowMapper*Test*"
# Relatório HTML: backend/target/pit-reports/index.html
# Detalhe XML:    backend/target/pit-reports/mutations.xml
```

### Evolução por Mutador (Antes vs. Depois)

| Mutador PIT (`DEFAULTS`) | Gerados | Mortos (Entrega 1) | Mortos (Trabalho 2) | Escore Final |
|---|:---:|:---:|:---:|:---:|
| `RemoveConditionalMutator_ORDER_ELSE` | 6 | 6 (100%) | **6 (100%)** | **100%** |
| `ConditionalsBoundaryMutator` | 6 | 3 (50%) | **6 (100%)** | **100%** |
| `RemoveConditionalMutator_EQUAL_ELSE` | 24 | 21 (88%) | **24 (100%)** | **100%** |
| `NullReturnValsMutator` | 9 | 9 (100%) | **9 (100%)** | **100%** |
| `EmptyObjectReturnValsMutator` | 2 | 1 (50%) | **2 (100%)** | **100%** |
| **Total** | **47** | **40 / 47 (85%)** | **47 / 47 (100%)** | **100%** |

### Diagnóstico e Eliminação dos 7 Mutantes Sobreviventes da Entrega 1

O teste de mutação expôs **7 mutantes não equivalentes** que sobreviviam mesmo com 98,4% de cobertura de ramos na Entrega 1 — evidenciando mascaramentos de entrada e lacunas de valor-limite que a técnica estrutural sozinha não detecta:

| # | Método / Linha | Mutador PIT | Por que sobrevivia na Entrega 1 | Teste do Trabalho 2 que matou o mutante |
|---|---|---|---|---|
| 1 | `resolveSide` L94 | `RemoveConditionalMutator_EQUAL_ELSE` (`sideValueMap != null` → `false`) | O `test10` usava chave `"ACHAT_PERSO"` (que contém `"ach"`) e `amount = "-1500.00"` (negativo). Mesmo removendo o bloco do mapa, o código caía na heurística e retornava `BUY` do mesmo jeito. | `RS1_sideValueMap_caseInsensitiveESemMascaramento…`, `RS1_sideValueMap_sobrescreveHeuristicaLexicaOposta` e `RS7_sideValueMap_valorDesconhecidoNoEnum…` |
| 2 | `resolveSide` L96 | `RemoveConditionalMutator_EQUAL_ELSE` (`e.getKey().equalsIgnoreCase(raw)` → `false`) | Mesmo mascaramento de entrada do `test10` acima. | `RS1_sideValueMap_caseInsensitiveESemMascaramento…`, `RS1_sideValueMap_sobrescreveHeuristicaLexicaOposta` e `RS7_sideValueMap_valorDesconhecidoNoEnum…` |
| 3 | `resolveSide` L104 | `RemoveConditionalMutator_EQUAL_ELSE` (`lower.contains("sale")` → `false`) | O `test15` (`"Direct Sale"`) passava `amount = "1500.00"` (positivo). Ao remover `contains("sale")`, o fluxo caía no fallback de `amount >= 0` e retornava `SELL` do mesmo jeito. | `RS2_tokensDeSellSemAmount_resolvemSellSemMascaramento` (com `amount = ""`, testando `"Direct Sale"` e `"RESALE"`) |
| 4 | `resolveSide` L114 | `ConditionalsBoundaryMutator` (`amount.signum() < 0` → `<= 0`) | Nenhum teste da Entrega 1 exercitava `amount == 0` no fallback de `resolveSide`. | `L4_inferenciaDeSidePeloSinalDeAmountEmTornoDeZero` (parâmetro `amount = "0"` esperando `SELL`) |
| 5 | `resolvePrice` L124 | `ConditionalsBoundaryMutator` (`price.signum() < 0` → `<= 0`) | Nenhum teste da Entrega 1 exercitava `unitPrice == 0` explícito. | `L3_precoUnitarioZeroEPositivo_eAceito` (parâmetro `unitPrice = "0"`) |
| 6 | `cell` L143 | `ConditionalsBoundaryMutator` (`index >= row.size()` → `>`) | O `test33` usava lista de tamanho 2 com índice 4 (`4 > 2`), nunca testando exatamente `index == row.size()`. | `L5_indiceExatamenteIgualAoTamanhoDaLista_retornaNullSemIndexOutOfBounds` (lista de tamanho 8 com `amount` no índice 8) |
| 7 | `cell` L144 | `EmptyObjectReturnValsMutator` (`return null` → `return ""`) | Todos os consumidores de `cell()` na Entrega 1 tratavam `""` e `null` igualmente (parsers devolviam `null`, `currency.isBlank()` era `true`), e nenhum teste verificava os argumentos passados ao mock `InstrumentFieldResolver`. | `V22_colunaNameNaoMapeada_passaNullExatoParaResolver` (via `verify(instrumentFieldResolver).resolve("AAPL", null)`) |

**Mutantes sobreviventes finais:** **0** (não há mutantes equivalentes remanescentes; escore real e efetivo de **47 / 47 = 100%**).

---

## 6. Evidências de Execução

O log completo de execução das duas suítes (95 testes, 0 falhas, 0 erros, 0 ignorados), da geração do relatório JaCoCo e da execução do PIT está registrado em [`log_terminal_trab2.txt`](log_terminal_trab2.txt).
