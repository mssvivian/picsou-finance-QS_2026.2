# Testes unitários com Mockito e técnica funcional: importação Finary (Vivian Souza)

**Disciplina:** COS482, Trabalho 2 (UFRJ 2026.2)
**Funcionalidade:** importação de arquivo Finary (.xlsx), `FinaryImportService` (`preview` e `executeImport`)

**Referência:** Aula 18, Teste Funcional (Delamaro, cap. 2).

Este documento projeta os casos de teste **a partir da especificação** (caixa-preta). Aqui a especificação é tanto a fonte dos casos quanto o oráculo. São três critérios:

1. **Particionamento em classes de equivalência**, dos domínios de **entrada e de saída**, seguindo as quatro diretrizes da aula:
   - intervalo: 1 classe válida e 2 inválidas;
   - conjunto de valores tratados de modos diferentes: 1 classe por valor e 1 inválida;
   - condição lógica: 1 válida e 1 inválida;
   - classe não uniforme: dividir.
2. **Análise do valor limite**: em cada fronteira, o limite e os valores logo abaixo e logo acima.
3. **Grafo causa-efeito / tabela de decisão**: para `executeImport`, em que a saída depende da **combinação** das condições.

Regras de montagem dos casos (Aula 18):
- **as classes válidas se acumulam**: um caso cobre o maior número possível delas;
- **cada classe inválida vai sozinha**, para evitar o *mascaramento*, em que o primeiro erro impede que o segundo seja avaliado.

No fim, a **matriz de rastreabilidade** liga cada classe aos testes já escritos (unitários, de integração e E2E) e aponta as lacunas.

---

## Testes unitários com Mockito (isolamento de dependências)

**Arquivo:** [`FinaryImportServiceFunctionalTest.java`](../../../backend/src/test/java/com/picsou/service/FinaryImportServiceFunctionalTest.java), que amplia o [`FinaryImportServiceTest.java`](../../../backend/src/test/java/com/picsou/service/FinaryImportServiceTest.java) da Entrega 1 (caminhos básicos de McCabe).

**O que fica isolado:** o serviço é instanciado com as cinco dependências trocadas por `@Mock` (`MockitoExtension`). Assim o teste roda sem Spring e sem banco, e cada teste controla exatamente o que as dependências devolvem.

| Dependência | Papel no serviço | Como o teste usa o mock |
|---|---|---|
| `AccountRepository` | Busca e grava contas | `findAllByMemberId…` devolve as contas do membro; `save` atribui um id à conta nova |
| `FamilyMemberRepository` | Confere o membro | `findById` devolve o membro, ou vazio (membro inexistente, I21) |
| `FinaryPersistenceHelper` | Grava transações e snapshots | Captura os argumentos ou **falha no meio** da importação |
| `TransactionRepository`, `BalanceSnapshotRepository` | Usados pelo serviço na reconstrução | Verificação de que a prévia não chama nada |
| `MultipartFile` (`mock(...)`) | O arquivo enviado | `getInputStream()` lança `IOException` (arquivo ilegível) |

**Organização (42 testes, em 4 grupos `@Nested`):**

| Grupo | Testes | Técnica do Mockito / objetivo |
|---|---|---|
| `IsolamentoComMockito` | 4 | Mock de `MultipartFile` que falha na leitura; `verifyNoMoreInteractions` (a prévia é somente leitura); **mock que falha** (Aula 13: o helper lança exceção na 1ª conta, a exceção propaga e o token continua válido para nova tentativa); `ArgumentCaptor` (no mapeamento misto, cada chamada do helper recebe a conta certa e todas as transações) |
| `ClassesDeEquivalenciaEValoresLimite` | 36 | Casos das seções 2 e 3 deste documento, vários com `@ParameterizedTest` (7 métodos parametrizados). O nome de cada teste cita a classe (V/I/S) ou o limite (L) que cobre |
| `ValidadeDaPrevia` | 1 | Limite L7 (prévia de 30 min) |
| `DefeitoSaldoMapExisting` | 1 | Regra R6 da tabela de decisão, defeito da [Issue #23](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/23) |

**Resultado (06/12/2026):** 42 testes, **40 passando** e **2 `@Disabled` de defeito** (I10, issue #9; R6, issue #23). Os dois falham quando ativados, como esperado enquanto o defeito existir. Somando a suíte da Entrega 1 (50 testes, 3 `@Disabled`), são 92 testes unitários da classe.

```bash
cd backend
mvn test -Dtest=FinaryImportServiceFunctionalTest
# Para ver os testes de defeito falhando:
mvn test -Dtest=FinaryImportServiceFunctionalTest -Djunit.jupiter.conditions.deactivate='org.junit.*DisabledCondition'
```

A cobertura de ramos (JaCoCo) e o escore de mutação (PIT, rodado com as duas suítes unitárias) estão em [ferramentas/](../ferramentas/README.md).

---

## 1. Especificação usada (requisitos funcionais)

Fontes: [`docs/features/finary-import.md`](../../../docs/features/finary-import.md), o formato da exportação do Finary e o comportamento esperado do usuário.

| ID | Requisito |
|---|---|
| RF-01 | O usuário envia um .xlsx exportado pelo Finary e recebe uma **prévia** com as contas encontradas, a quantidade de transações de cada conta, o tipo sugerido e as contas já existentes dele no Picsou. |
| RF-02 | Contas são lidas das abas de categoria (Checkings, Savings, Investments, Real Estate, Cryptos, Fonds Euro, Commodities, Credits, Other Assets, Startups), com as colunas Name, Institution, Balance e Currency. |
| RF-03 | Transações são lidas da aba Transactions, com as colunas Category, Date, Name, Amount, Type, Account, Institution e Currency. |
| RF-04 | Linhas inválidas **não abortam** a importação: só a linha é descartada. |
| RF-05 | Para cada conta da prévia, o usuário escolhe **SKIP**, **MAP_EXISTING** (vincular a uma conta sua) ou **CREATE_NEW** (criar uma conta). |
| RF-06 | Ao importar: as transações da conta são gravadas (substituindo as importadas antes e preservando as manuais), e o histórico de saldo é reconstruído a partir do saldo atual. |
| RF-07 | A prévia vale por **30 minutos** e é de **uso único**. |
| RF-08 | O usuário só enxerga e altera as **próprias** contas. |

---

## 2. Classes de equivalência

Convenção: **V** = classe válida, **I** = classe inválida.

### 2.1 Arquivo (entrada de `preview`)

| Condição de entrada | Classes válidas | Classes inválidas |
|---|---|---|
| Formato do arquivo | **V1** .xlsx legível | **I1** não é planilha (texto, binário qualquer, corrompido) |
| Abas de categoria presentes | **V2** todas as abas · **V3** só algumas · **V4** nenhuma (só Transactions) | (ausência é válida pela RF-02) |
| Aba Transactions | **V5** presente com linhas · **V6** presente só com cabeçalho · **V7** ausente | (ausência é válida) |
| Linha física | **V8** linha existe | **I2** linha vazia/inexistente no meio da aba |
| Nome da aba de conta *(diretriz 2: cada valor tem um tratamento diferente, pois define o tipo sugerido)* | **V42** Checkings → CHECKING · **V43** Savings → SAVINGS · **V44** Investments → COMPTE_TITRES · **V45** Cryptos → CRYPTO · **V46** Real Estate, Fonds Euro, Commodities, Credits, Other Assets, Startups → OTHER · **V47** nome conhecido com outra caixa (`checkings`, `CHECKINGS`) → lido como a categoria canônica | **I27** aba com nome desconhecido (por exemplo, `Loans`, `Checking`): é ignorada |

### 2.2 Linha de conta (abas de categoria)

| Campo | Classes válidas | Classes inválidas |
|---|---|---|
| Name | **V9** texto não vazio | **I3** célula ausente · **I4** texto em branco (`"   "`) |
| Institution | **V10** texto · **V11** ausente (vira `""`) | — |
| Balance | **V12** numérico positivo · **V13** zero · **V14** negativo (dívida, aba Credits) | **I5** texto · **I6** ausente · **I7** fórmula |
| Currency | **V15** texto (`EUR`, `USD`) · **V16** ausente (vira `EUR`) | — |
| Espaços nas bordas | **V17** `"  Conta  "` vira `"Conta"` | — |

### 2.3 Linha de transação (aba Transactions)

| Campo | Classes válidas | Classes inválidas |
|---|---|---|
| Date | **V18** texto `yyyy-MM-dd` | **I8** ausente · **I9** texto em outro formato (`dd/MM/yyyy`, `yyyy/MM/dd`) · **I10** célula de **data do Excel** (numérica) · **I11** data impossível (`2024-02-30`) |
| Amount | **V19** positivo (receita) · **V20** negativo (despesa) · **V21** zero | **I12** texto · **I13** ausente |
| Account | **V22** nome de uma conta do arquivo (comparação sem distinguir maiúsculas) | **I14** ausente · **I15** nome sem conta correspondente (a transação fica órfã) |
| Name, Type, Category | **V23** texto · **V24** ausente (vira `""`) | — |
| Currency | **V25** texto · **V26** ausente (vira `EUR`) | — |
| Tipo de célula de texto | **V27** STRING · **V28** NUMERIC (vira inteiro em texto) | **I16** FORMULA · **I17** BOOLEAN/BLANK/ERROR |

> **Diretriz 4 aplicada na prática (classe revisada):** a hipótese inicial punha `checkings` (caixa diferente) em I27. O teste mostrou que o Apache POI procura abas sem distinguir maiúsculas, o que atende à especificação (aceitar o arquivo que o usuário tem). A classe foi dividida em V47 (aceita) e I27 (nomes realmente desconhecidos). "A classe é uma hipótese sobre o programa, e hipótese se revisa" (Aula 18).

> **Atenção, especificação × implementação:** pela especificação, **I9, I10 e I16 deveriam ser classes válidas**. Um usuário que abre a exportação no Excel e salva de novo pode trocar as datas por células de data ou fórmulas. A implementação as trata como inválidas e **descarta a linha em silêncio**. Esses são os defeitos das issues **#9** (formatos de data) e **#10** (fórmula). Os testes dessas classes estão marcados com `@Disabled` como testes de defeito.

### 2.4 Requisição de importação (`executeImport`)

| Condição | Classes válidas | Classes inválidas |
|---|---|---|
| `fileToken` | **V29** de uma prévia recente e não usada | **I18** inexistente · **I19** já usado · **I20** expirado (> 30 min) |
| Membro | **V30** existe | **I21** não existe |
| Identificação da conta no mapeamento | **V31** `finaryId` · **V32** sem `finaryId`, com categoria + nome | **I22** não corresponde a nenhuma conta da prévia (ignorado) |
| Ação | **V33** SKIP · **V34** MAP_EXISTING · **V35** CREATE_NEW | **I23** ausente (`null`) |
| Conta-alvo (MAP_EXISTING) | **V36** conta do próprio membro | **I24** conta de outro membro · **I25** id inexistente |
| Cor (CREATE_NEW) | **V37** informada · **V38** ausente (usa a cor padrão do tipo) | — |
| Lista de mapeamentos | **V39** com itens · **V40** vazia | — |
| Contas homônimas na mesma categoria | **V41** nomes distintos | **I26** dois "Livret A" em Savings (issue **#8**: a 2ª é perdida) |

### 2.5 Domínio de saída

Sem classes de saída, o teste acerta a validação e erra a regra de negócio (Aula 18). As saídas da importação particionam-se assim:

| Saída | Classes válidas |
|---|---|
| Resposta da prévia | **S1** prévia com contas e transações · **S2** prévia com contas e 0 transações · **S3** prévia vazia (planilha sem nenhuma aba reconhecida) |
| Resposta de erro | **S4** 400, arquivo inválido · **S5** 400, prévia expirada ou já usada · **S6** 400, conta-alvo não encontrada · **S7** 404, membro não encontrado · **S8** 415, Content-Type errado |
| Contadores do resultado | **S9** só criadas · **S10** só mapeadas · **S11** só ignoradas · **S12** combinação de criadas, mapeadas e ignoradas |
| Histórico de saldo gerado por conta | **S13** 1 snapshot (conta sem transações) · **S14** 1 + N snapshots (N datas distintas) · **S15** datas repetidas colapsam num snapshot só |
| Saldo reconstruído de um ponto passado | **S16** positivo · **S17** zero · **S18** negativo (as transações somam mais que o saldo atual) |

---

## 3. Valores-limite

Diretriz: testar **o limite e os valores logo abaixo e logo acima**. Nas condições de quantidade: a quantidade limite, uma unidade abaixo e uma acima.

| ID | Fronteira | Logo abaixo | Limite | Logo acima | Por quê |
|---|---|---|---|---|---|
| L1 | Linhas de dados de uma aba (quantidade) | 0 linhas (só cabeçalho) | 1 linha | 2 linhas | O laço começa no índice 1 (pula o cabeçalho) e vai até `getLastRowNum()`; erro clássico de ±1 |
| L2 | Tamanho do Name da conta | `""` / `" "` (inválido) | `"A"` (1 caractere) | `"AB"` | Fronteira entre em branco e não vazio |
| L3 | Balance | −0,01 | 0 | 0,01 | Mudança de sinal: dívida, vazio, ativo |
| L4 | Amount | −0,01 | 0 | 0,01 | A reconstrução subtrai o valor, e o sinal inverte o efeito |
| L5 | Dia do mês (fevereiro) | `2024-02-28` | `2024-02-29` (bissexto, válido) | `2024-02-30` (inválido); e `2023-02-29` (inválido) | Borda do calendário |
| L6 | Data da transação × hoje | ontem | hoje | amanhã | "Hoje" é removido do mapa para não duplicar o snapshot-âncora; data futura não tem tratamento especificado |
| L7 | Validade da prévia (30 min) | 29 min 59 s (fica) | 30 min 00 s | 30 min 01 s (sai) | O critério é `parsedAt.isBefore(agora − 1800 s)` |
| L8 | Tamanho do upload (10 MB) | 10 MB − 1 byte (aceito) | 10 MB (aceito) | 10 MB + 1 byte (413) | `spring.servlet.multipart.max-file-size` |
| L9 | Transações por conta (quantidade) | 0 (1 snapshot) | 1 | 2 na mesma data (1 snapshot para a data) | Ramo "sem transações" e colapso de datas repetidas (S13 a S15) |
| L10 | Saldo reconstruído (saída) | −0,01 | 0 | 0,01 | Limite de **saída** (S16 a S18): obtido escolhendo `Amount = Balance` e variando ±0,01 |

---

## 4. Tabela de decisão: `executeImport` (uma linha de mapeamento)

Condições: **C1** o token está em cache; **C2** o membro existe; **C3** o mapeamento corresponde a uma conta da prévia; **C4** ação; **C5** conta-alvo é do membro (só MAP_EXISTING).

| Regra | C1 | C2 | C3 | C4 | C5 | Ação esperada |
|---|---|---|---|---|---|---|
| R1 | N | – | – | – | – | Erro "Preview expired or invalid" (HTTP 400); nada gravado |
| R2 | S | N | – | – | – | `ResourceNotFoundException` (HTTP 404); nada gravado |
| R3 | S | S | N | – | – | Mapeamento ignorado; nenhum contador muda |
| R4 | S | S | S | SKIP | – | `accountsSkipped + 1`; nada gravado para a conta |
| R5 | S | S | S | MAP_EXISTING | N | Erro "Account X not found"; a conta alheia não é tocada |
| R6 | S | S | S | MAP_EXISTING | S | `accountsMapped + 1`; transações e snapshots substituídos; as manuais ficam |
| R7 | S | S | S | CREATE_NEW | – | `accountsCreated + 1`; conta criada (`externalAccountId = finary_<cat>_<slug>`, `isManual`); transações e snapshots gravados |
| R8 | S | S | S | null | – | Nenhum contador muda; nada gravado |
| R9 | S (após sucesso) | – | – | – | – | O token sai do cache; uma nova chamada cai na R1 |

---

## 5. Matriz de rastreabilidade

Abreviações:
- **U** = `FinaryImportServiceTest` (unitário, Trabalho 1);
- **UF** = `FinaryImportServiceFunctionalTest` (unitário, Trabalho 2);
- **IH** = `FinaryImportControllerIT`;
- **IS** = `FinaryImportServiceIT`;
- **E2E** = `finary-import.spec.ts` (Playwright);
- **SEL** = `system-tests-selenium` (Selenium);
- **M** = TestLink dd-3 (manual).

| Classe / regra / limite | Teste(s) | Situação |
|---|---|---|
| V1, RF-01 | U `preview_p01`, IH-01, IS-01, E2E-01, SEL-01, M dd-3 | ✅ |
| I1 | U `preview_p02`, IH-04, E2E-02, SEL-02 | ✅ |
| V2, V3, V4 | U `parseXlsx_p01`, `parseXlsx_p02` | ✅ |
| V5, V6, V7 | U `parseXlsx_p01`, `p12`, `p11` | ✅ |
| I2 | U `parseXlsx_p04`, `p13` | ✅ |
| V8, V9, V10, V15, V17, V23, V25 | U `parseXlsx_p01` (classes válidas acumuladas num caso) | ✅ |
| I3, I4 | U `parseXlsx_p05`, `p06` | ✅ |
| V11 | U `parseXlsx_p08` | ✅ |
| V12, V13, V14 | UF `L3_saldoEmTornoDeZero_eAceito` (−0,01 / 0 / 0,01), IS-01 | ✅ |
| I5, I6 | U `parseXlsx_p07`, `cellNumeric_p02`, `cellNumeric_p01` | ✅ |
| I7 | U `cellNumeric_p02` (célula não NUMERIC; a fórmula cai no mesmo ramo) | ✅ |
| V16 | U `parseXlsx_p09` | ✅ |
| V18 | U `parseXlsx_p01`, IS-01 | ✅ |
| I8 | U `parseXlsx_p14` | ✅ |
| I9 | U `parseXlsx_p21`, U `extra_preview_unparseableDate…` (`@Disabled`, #9) | ✅ defeito documentado |
| I10 | UF `I10_dataComoCelulaDeDataDoExcel_eAceita` (`@Disabled`, #9) | ✅ defeito documentado |
| I11 | UF `L5_dataImpossivel_comportamentoAtual_eAjustadaParaOUltimoDiaDoMes` | ✅ comportamento aceito (ver seção 6) |
| V19, V20, V21 | UF `L4_valorEmTornoDeZero_eAceito`, IS-01, E2E-01, SEL-01 | ✅ |
| I12, I13 | U `parseXlsx_p15` | ✅ |
| V22 | U `preview_p01`, UF `V22_nomeDaContaNaTransacao_ignoraCaixa`, IS-01 | ✅ |
| I14 | U `parseXlsx_p16` | ✅ |
| I15 | UF `I15_transacaoOrfa_contaNoTotalMasEmNenhumaConta` | ✅ |
| V24 | U `parseXlsx_p17`, `p18`, `p19` | ✅ |
| V26 | U `parseXlsx_p20` | ✅ |
| V27, V28, I17 | U `cellString_p02`, `p03`, `p04` | ✅ |
| I16 | U `extra_cellString_formulaCell…` (`@Disabled`, #10) | ✅ defeito documentado |
| R1 / I18 | U `executeImport_p01`, IH-06 | ✅ |
| R9 / I19 | U `executeImport_p02`, IS-04 | ✅ |
| I20 | U `cleanupExpiredCache_p01`, UF `L7_previaEmTornoDeTrintaMinutos` | ✅ |
| R2 / I21 / V30 | U `extra_executeImport_throwsNotFound…`, IH-07, IS-05 | ✅ |
| V29, V39 | U `executeImport_p03`, IS-01 | ✅ |
| V31, V32 | U `executeImport_p03`, `p04` | ✅ |
| R3 / I22 | U `executeImport_p05` | ✅ |
| R4 / V33 | U `executeImport_p06`, IS-01, E2E-01, SEL-01 | ✅ |
| R6 / V34, V36 | U `executeImport_p07`, IS-02 | ✅ |
| R5 / I24 | U `extra_…mapExistingToAnAccountOfAnotherMember…`, IS-03 | ✅ |
| I25 | UF `I25_mapExistingComIdInexistente…` | ✅ |
| R7 / V35 | U `executeImport_p08`, IS-01, E2E-01, SEL-01 | ✅ |
| V37, V38 | U `executeImport_p08`, `p09` | ✅ |
| R8 / I23 | U `executeImport_p10` | ✅ |
| V40 | U `executeImport_p02` | ✅ |
| V41 | U `preview_p01`, IS-01 | ✅ |
| I26 | U `extra_preview_twoAccountsWithSameName…` (`@Disabled`, #8), U `extra_executeImport_duplicateAccounts…` | ✅ defeito documentado |
| V42 a V46 | UF `V42aV46_cadaCategoria_sugereOTipoCorrespondente` (10 abas) | ✅ |
| V47 | UF `V47_abaComCaixaDiferente_eAceitaComCategoriaCanonica` | ✅ |
| I27 / S3 | UF `I27_abaDesconhecida_eIgnoradaEAPreviaFicaVazia` | ✅ |
| S1, S2 | IS-01, IS-06 | ✅ |
| S4, S5, S6, S7, S8 | IH-04, IH-06, IS-03, IH-07, IH-02 | ✅ |
| S9, S10, S11, S12 | IS-01, IS-02, U `executeImport_p06`, UF `…mapeamentoMisto…`, E2E-01 | ✅ |
| S13, S14, S15 | IS-06, IS-01, IS `L9_duasTransacoesNaMesmaData…` | ✅ |
| S16, S17, S18 | IS `L10_saldoReconstruidoEmTornoDeZero` | ✅ |
| L1 | U `parseXlsx_p03` (0), `p01` (1), `p04` | ✅ |
| L2 | U `parseXlsx_p05`, `p06`, UF `L2_nomeComUmCaractere_eAceito` | ✅ |
| L3 | UF `L3_saldoEmTornoDeZero_eAceito` | ✅ |
| L4 | UF `L4_valorEmTornoDeZero_eAceito` | ✅ |
| L5 | UF `L5_datasValidasNaFronteiraDoCalendario…`, `L5_dataImpossivel…` | ✅ revelou o ajuste de datas impossíveis (aceito) |
| L6 | IS `L6_transacaoComADataDeHoje…` | ✅ |
| L7 | UF `L7_previaEmTornoDeTrintaMinutos` (29:59 e 30:01) | ⚠️ parcial: 30:00 exato não é determinístico (ver abaixo) |
| L8 | E2E "limite de tamanho do upload" (500 KB, 5 MB, 10 MB + 1 B) | ✅ **revelou a [Issue #24](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/24)** |
| L9 | IS-06 (0), IS-01, IS `L9_…MesmaData…` | ✅ |
| L10 | IS `L10_saldoReconstruidoEmTornoDeZero` | ✅ |
| RF-08 | IS-03, U `extra_…anotherMember…`, SEL-03 (sem login não há acesso) | ✅ |
| *Defeito de especificação × código* | UF `mapExisting_atualizaOSaldoDaContaComOSaldoDoArquivo` (`@Disabled`) | ✅ **defeito novo ([Issue #23](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/23))** |

**Por que L7 fica parcial:** o serviço chama `Instant.now()` diretamente, sem um `java.time.Clock` injetável, então o teste não consegue congelar o tempo exatamente em 30:00. É uma **observação de testabilidade** (Manutenibilidade, ISO/IEC 25010). A correção seria injetar um `Clock` no construtor.

### Cobertura funcional

| Critério | Requisitos | Cobertos | % |
|---|---|---|---|
| Classes de equivalência de entrada | 74 (47 válidas, 27 inválidas) | 74 | **100%** |
| Classes de equivalência de saída | 18 | 18 | **100%** |
| Regras da tabela de decisão | 9 | 9 | **100%** |
| Fronteiras de valor limite | 10 | 9 completas + 1 parcial (L7) | **95%** |

As classes que a especificação considera válidas mas o sistema rejeita (I9, I10, I16) contam como cobertas: o teste existe e **falha** enquanto o defeito existir (`@Disabled` ou `test.fail`).

> As células IS foram executadas em 04/12/2026: `FinaryImportServiceIT` passou 11/11 com PostgreSQL real (ver [testes_integracao_e_sistema/](../testes_integracao_e_sistema/README.md)).

## 6. Defeitos revelados pela técnica funcional

| Defeito | Critério que revelou | Issue |
|---|---|---|
| MAP_EXISTING não atualiza o saldo, contra a especificação | Tabela de decisão R6 (efeito esperado tirado da especificação) | [Issue #23](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/23) |
| Upload acima de ~1 MB rejeitado pelo nginx (limite declarado: 10 MB) | Valor limite L8 | [Issue #24](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/24) |
| Data como célula de data do Excel é descartada | Classe I10 | [#9](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/9) (nova evidência) |


**Comportamento observado e aceito (não é defeito).** A análise de valor limite L5 (classe I11) mostrou que uma data impossível não é descartada: o `DateTimeFormatter` usa `ResolverStyle.SMART` e a ajusta para o último dia válido do mês (`2024-02-30` vira `2024-02-29`). Esse comportamento foi aceito, porque a exportação do Finary gera as datas a partir do calendário, e uma data impossível não aparece num arquivo real. O teste `L5_dataImpossivel_comportamentoAtual_eAjustadaParaOUltimoDiaDoMes` fixa o comportamento, para que uma mudança no parser seja percebida.
