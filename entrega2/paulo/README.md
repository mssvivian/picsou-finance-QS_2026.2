# Entrega 2 — Paulo César Vaz

COS482 · UFRJ · Picsou Finance · Amortização de empréstimos

Classe avaliada: [`LoanAmortizationService`](../../backend/src/main/java/com/picsou/service/LoanAmortizationService.java). O cálculo percorre o cronograma mensal, trata juros, seguro, arredondamento e determina o saldo na data de referência. A [Entrega 1](../../entrega1/paulo/README.md) reúne o grafo, os testes de origem e os casos manuais.

## Evidências para o relatório

| Item | Resultado e artefato |
| --- | --- |
| Unidade | 40 aprovações no escopo de empréstimos, sendo 8 novos casos de cálculo e 1 caso com Mockito para a entrada do serviço de contas. 2 reproduções opt-in da Entrega 1. Os testes da classe calculam com objetos reais porque ela não tem colaboradores externos. [Suíte-base](../../backend/src/test/java/com/picsou/service/LoanAmortizationServiceTest.java) · [Ampliação](../../backend/src/test/java/com/picsou/service/LoanAmortizationServiceEntrega2Test.java) · [Teste com Mockito](../../backend/src/test/java/com/picsou/service/AccountServiceLoanSummaryTest.java) |
| Integração | 3/3 via Failsafe. `AccountService` e `LoanAmortizationService` reais. Mockito isola repositórios e colaboradores externos ao cálculo. Verifica contrato armazenado, dívida ausente e recusa de outro membro antes da consulta da dívida. [Teste](../../backend/src/test/java/com/picsou/service/LoanAmortizationServiceIT.java) |
| Funcional | Classes de equivalência, limites e decisões na matriz abaixo. |
| Estrutural | **43/44 ramos (97,73%)**, meta ≥ 80%. Critério do grupo usa o contador `BRANCH` do JaCoCo, que conta ramos de decisão instrumentados e não cobre arestas excepcionais. [Captura](prints/jacoco.png) |
| Baseada em defeitos | **34/41 mutantes mortos (82,93%)**, meta ≥ 80%, com o PIT sobre a mesma classe. Os mutantes sem cobertura entram no denominador. |
| Sistema | **1/1 E2E aprovado** em Chrome com backend e PostgreSQL reais, em inglês. Em 05/12, a execução isolada no commit `8184a94` levou 12,5 s. O caso cria um empréstimo de 1.200, verifica três parcelas de 400, altera o principal para 1.500 e verifica três parcelas de 500 e saldo final zero após recarga. O contrato fica persistido e o serviço recalcula o cronograma. [Teste](../../frontend/e2e-emprestimos/loan-amortization.spec.ts) · [Captura](prints/e2e-pcv-01.png) |
| Inspeção | **1 → 0 achados** no InspectJava, analisador de AST do JDK 21, com as mesmas três regras para a mesma classe. QS003 detectou a variável local `capitalForCurrentMonth` na linha 85. Foram removidos o cálculo, a atribuição e a condição que só atualizava essa variável. [Antes](prints/inspecao-antes.png) · [Depois](prints/inspecao-depois.png) · [Analisador](InspectJava.java) |
| ISO/IEC 25010:2023 | Níveis e critérios das nove características na [contribuição proposta para a seção 10](QUALIDADE.md). |

## Técnica funcional

| Condição ou limite | Resultado esperado | Teste |
| --- | --- | --- |
| Juros zero ou positivos; parcela automática ou informada | Calcula parcela automática e juros. A última parcela absorve arredondamento e encerra o saldo. | `automaticZeroRate_allInstallmentsAndTotalsMatchContract`, `positiveRate_singleInstallmentHasExactInterest`, `explicitRoundedPayment_lastInstallmentAbsorbsOneCent`, `computesScheduleWithoutAnExplicitReferenceDate` |
| Prazo ausente, incompleto ou não crescente | Cronograma vazio. | `invalidOrIncompleteTerm_producesEmptySchedule` |
| Antes, no início, antes/no dia nominal da primeira parcela, na data final ou após o término | Confere parcelas pagas e restantes, saldo e capital amortizado. A contagem usa meses de calendário na implementação existente. | `repaymentBoundary_reconcilesWholeSummary`, `fixedReferenceDate_repaymentAndRemainingBalanceMatchElapsedMonths` |
| Principal zero ou parcela maior que o saldo | Percentual sem divisão por zero e saldo não negativo. | `zeroPrincipal_percentageDoesNotDivideByZero`, `paymentAbovePrincipal_capsCapitalWithoutNegativeBalance` |
| Juros, seguro e tarifa presentes | A soma de capital, juros e seguro coincide com a parcela. A tarifa entra no custo, e o resumo usa os componentes da última parcela paga. | `rateAndInsurance_invariantsHoldForEveryInstallment` |
| Conta do membro com dívida, sem dívida ou conta de outro membro | Cronograma calculado, dívida ausente rejeitada ou acesso negado antes de carregar a dívida, respectivamente. | Três casos de `LoanAmortizationServiceIT` |
| Contrato automático válido editado | Novo principal e novo cronograma observáveis após recarregar a conta. | `E2E-PCV-01` |

As reproduções [#4, centavo da parcela automática](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/4) e [#5, seguro na parcela automática](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/5) vêm da Entrega 1. O [teste opt-in](../../backend/src/test/java/com/picsou/service/LoanAmortizationServiceDefectTest.java) preserva as asserções de comportamento desejado. A alteração de inspeção é de manutenibilidade.

### Mutantes não mortos

O [XML do PIT filtrado para empréstimos](pit-emprestimos.xml) preserva os 41 registros do relatório da campanha de 05/12 às 12h38, executada no PowerShell normal com PIT 1.30.2 e operadores `DEFAULTS`. A tentativa de reproduzir na branch isolada foi interrompida pela restrição de socket local da sessão. O arquivo de produção usado na inspeção e na campanha tem o mesmo SHA-256 do arquivo na branch.

| Estado | Linha e alteração | Interpretação |
| --- | --- | --- |
| Sobreviveu | 92, limite da comparação entre capital da parcela e saldo | No caso de igualdade, a atribuição repetiria o mesmo valor numérico. A equivalência não foi certificada para todos os casos de escala decimal. |
| Sobreviveu | 121, limite da comparação de parcelas pagas com o tamanho do cronograma | Com todas as parcelas pagas, a última parcela já leva o saldo a zero nos casos testados. |
| Sobreviveu | 121, força o caminho que consulta a última parcela paga | Os casos testados dão zero em ambos os caminhos quando o cronograma está quitado. |
| Não coberto | 99, troca subtração por soma no cálculo alternativo da data | O ramo pressupõe início ausente com cronograma não vazio. A validação do prazo produz cronograma vazio quando falta o início. |
| Sobreviveu | 182, ignora a rejeição de término não posterior ao início | Os casos com datas iguais ou invertidas ainda resultam em zero meses após o cálculo e o limite inferior. |
| Sobreviveu | 188, ignora a saída antecipada para zero parcelas | Com datas válidas, o limite do cálculo seguinte mantém zero parcelas pagas. |
| Sobreviveu | 189, ignora a saída antecipada quando a referência não é posterior ao início | No início ou antes dele, o cálculo por mês de calendário, limitado inferiormente a zero, continua retornando zero nos casos testados. |

Nenhum mutante foi excluído como equivalente.

## Reprodução

No diretório `backend`, com Java 21 e Maven, usando os plugins do POM comum do PR #21:

```powershell
mvn clean verify org.jacoco:jacoco-maven-plugin:0.8.12:report
mvn test-compile '-Djacoco.skip=true' '-DtargetClasses=com.picsou.service.LoanAmortizationService' '-DtargetTests=com.picsou.service.LoanAmortizationService*Test*' org.pitest:pitest-maven:1.30.2:mutationCoverage
```

O JaCoCo 0.8.12 escreve em `target/site/jacoco/` e o PIT 1.30.2 em `target/pit-reports/`. O segundo comando mede só a classe escolhida. Para a inspeção, executar o analisador em Java 21 sobre a classe original da base `d6e48a0` e sobre a corrigida, passando primeiro o caminho do TSV de saída e depois o arquivo Java de entrada.

No diretório `frontend`, com Docker Desktop, Chrome, Node.js, Bun e o JAR gerado pelo `verify`:

```powershell
bun install --frozen-lockfile
.\e2e-emprestimos\Executar-Local.ps1
```

O [roteiro local](../../frontend/e2e-emprestimos/Executar-Local.ps1) usa PostgreSQL descartável com porta dinâmica e grava evidências em `frontend/test-results/`. A aprovação registrada é da execução isolada do cenário por Paulo, antes do novo pacote de backend desta branch.

## Consolidação com o grupo

Transferir esta contribuição para as subseções individuais do Google Docs com a conta de Paulo. Adicionar ao README da raiz o link do relatório e os links diretos desta contribuição junto aos dos demais integrantes. A avaliação considera os artefatos já integrados à `main`.
