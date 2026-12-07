# Inspeção de código com SonarQube: `FinaryImportService`

**Data:** 04/12/2026 · **Servidor:** SonarQube Community Build v26.12 (local, `docker-compose.sonar.yml`) · **Projeto:** `picsou-backend`

## 1. Configuração da análise

- **Perfil de qualidade:** **Sonar way extended** (perfil oficial da SonarSource, 326 regras Java).
  - O perfil padrão desta versão, *Sonar way core* (263 regras), apontou só **1** issue na classe e deixou passar uma complexidade cognitiva de 55 num único método, porque não tem a regra S3776.
  - Por isso escolhi o *extended*: ele é o perfil oficial mais completo que ainda não traz regras só de estilo, como o *comprehensive* (608 regras).
  - Os dois resultados estão registrados abaixo, para não esconder o do perfil padrão.
- **Cobertura:** o Sonar importa o `jacoco.xml` gerado pelo `mvn verify`.
- **Comando:**
  ```bash
  mvn verify sonar:sonar -Dsonar.token=<token>
  ```

## 2. Antes

![Issues antes](prints/sonar_antes_issues.png)

| # | Linha | Regra | Qualidade / severidade | Mensagem | Perfil que acusa |
|---|---|---|---|---|---|
| 1 | 294 (`slugify`) | `java:S5850` | Confiabilidade / Média | *Group parts of the regex together to make the intended operator precedence explicit.* | core e extended |
| 2 | 192 (`parseXlsx`) | `java:S3776` | Manutenibilidade / Alta | *Refactor this method to reduce its Cognitive Complexity from 55 to the 15 allowed.* | extended |

**Métricas da classe:** complexidade cognitiva **74**; complexidade ciclomática 50; 0 vulnerabilidades; 0 *security hotspots*; 0% de duplicação; cobertura de ramos de 100%.

**Mais prints do "antes"** (análise de 05/12/2026 do código do commit `5ee3cc1`, anterior à refatoração, no mesmo perfil):

- [Issue S3776 aberta](prints/sonar_antes_issue_S3776.png): o `parseXlsx` inteiro, com os 20 pontos que somam a complexidade cognitiva de 55 (cada `+1`, `+2 (incl 1 for nesting)` etc. marca um `if`, `for`, `catch` ou ternário e o peso do aninhamento).
- [Issue S5850 aberta](prints/sonar_antes_issue_S5850.png): a regex `^_|_$` de `slugify`, na linha 294.
- [Medidas: complexidade cognitiva 74](prints/sonar_antes_medidas_complexidade_cognitiva.png) · [ciclomática 50](prints/sonar_antes_medidas_complexidade_ciclomatica.png).

![S3776 antes: parseXlsx com os 20 incrementos de complexidade](prints/sonar_antes_issue_S3776.png)

## 3. Correções

### Issue 1, S5850: regex ambígua (`slugify`)

```java
// antes
.replaceAll("^_|_$", "");
// depois
.replaceAll("(^_)|(_$)", "");
```

- A regex já funcionava, porque a precedência de `|` é a menor e a leitura "início OU fim" é a correta.
- O problema é que ela confunde quem lê, que pode entender `^(_|_)$`.
- Os grupos explícitos não mudam o comportamento: os testes de `slugify`, que gera o `externalAccountId`, continuam passando.

### Issue 2, S3776: complexidade cognitiva de `parseXlsx`

`parseXlsx` fazia tudo num método só, com laços aninhados, `try/catch` dentro do laço, condições compostas e 6 operadores ternários. Dividi o método por responsabilidade:

| Método | Responsabilidade | V(G) (JaCoCo) |
|---|---|---|
| `parseXlsx` | Orquestra: percorre as abas de categoria e a aba Transactions | 4 (era **22**) |
| `parseAccountSheet` | Percorre as linhas de uma aba de contas e descarta as malformadas | 4 |
| `parseAccountRow` | Converte uma linha em conta, ou devolve `null` se faltar nome ou saldo | 4 |
| `parseTransactionSheet` | Percorre as linhas da aba Transactions e descarta as com data inválida ou malformadas | 4 |
| `parseTransactionRow` | Converte uma linha em transação, ou devolve `null` se faltar data, valor ou conta | 4 |
| `trimOrDefault` | Substitui os 6 ternários `x != null ? x.trim() : padrão` | 2 |

Cuidados para a refatoração **não mudar o comportamento**:

- A assinatura de `parseXlsx` ficou igual. Os testes do Trabalho 1 a chamam por reflexão e continuaram passando sem nenhuma alteração.
- Os `try/catch` continuam envolvendo cada linha, com as mesmas mensagens de log. Uma linha ruim é descartada e não derruba a planilha.
- A condição positiva `dateStr != null && amount != null && accountName != null` virou a cláusula de guarda equivalente `dateStr == null || amount == null || accountName == null → return null` (lei de De Morgan).
- Removi a variável `institution` da aba Transactions, que era lida e nunca usada (código morto).

### Limpeza adicional (não apontada pelo Sonar)

- Em `executeImport`, `com.picsou.dto.FinaryMappingAction.SKIP` virou `FinaryMappingAction.SKIP`. O pacote `com.picsou.dto.*` já estava importado, então o nome totalmente qualificado era ruído.

## 4. Depois

![Issues depois](prints/sonar_depois_issues.png)

| Métrica da classe | Antes | Depois |
|---|---|---|
| Issues (Sonar way extended) | 2 | **0** |
| Bugs (confiabilidade) | 1 | **0** |
| Complexidade cognitiva | 74 | **44** |
| Complexidade ciclomática (soma dos métodos) | 50 | 52 |
| V(G) máximo de um método | 22 (`parseXlsx`) | **10** (`executeImport`) |
| Cobertura de ramos (JaCoCo) | 65/65 (100%) | **59/59 (100%)** |
| Cobertura de linhas | 163/163 | **167/167** |
| Escore de mutação (PIT) | 54/56 (96%) | **55/58 (95%)** |
| Testes do projeto | todos passando | **todos passando** (`mvn verify`, com os testes de integração com Docker) |

**Por que o número de ramos caiu de 65 para 59:** os 6 ternários repetidos (12 ramos) viraram um único `trimOrDefault` (2 ramos), e as cláusulas de guarda acrescentaram ramos novos. Ou seja, a mesma lógica passou a ter menos caminhos duplicados.

**Mutantes sobreviventes depois da refatoração:** são 3, todos **equivalentes**, com a justificativa registrada em [ferramentas/](../ferramentas/README.md). Os dois `row == null` são os de antes. O terceiro é a guarda `dateStr == null` (ou `accountName == null`) de `parseTransactionRow`: sem ela, o `.trim()` lança NPE, o `catch (Exception)` da linha a captura e a linha é descartada do mesmo jeito. Apliquei os dois mutantes à mão e rodei a suíte, que passou nos dois casos; isso confirma que nenhum teste consegue distinguir o comportamento, só a mensagem de log muda.

**Três números de complexidade ciclomática para o mesmo código:** a Entrega 1 registrou WMC = **44** (soma do V(G) calculado à mão nos 8 métodos com os grafos de McCabe), o JaCoCo mediu **51** e o Sonar, **50**. A diferença vem da regra de contagem de cada um: o JaCoCo conta os métodos sintéticos das lambdas e cada ramo do bytecode, e o Sonar conta `&&`, `||` e ternários de um jeito próprio. Para comparar antes e depois, este documento usa sempre a mesma ferramenta (Sonar: 50 → 52).

**Por que a ciclomática subiu de 50 para 52:** ela é a soma do V(G) de cada método, e cada método novo traz seu próprio +1. Os 4 métodos extraídos de `parseXlsx` somam mais do que o método original, mas nenhum passa de V(G) = 4. A métrica que mede a dificuldade de leitura, a cognitiva, caiu 40% (74 → 44), porque o aninhamento desapareceu.

**Mais prints do "depois"** (análise de 05/12/2026 do código atual):

- [Código de `parseXlsx` e dos métodos extraídos](prints/sonar_depois_codigo_parseXlsx.png): `parseXlsx` virou um orquestrador de 12 linhas que chama `parseAccountSheet`/`parseAccountRow` e `parseTransactionSheet`/`parseTransactionRow`, com cláusulas de guarda em vez de `if` aninhados.
- [Código de `slugify`](prints/sonar_depois_codigo_slugify.png): a regex agrupada `(^_)|(_$)`, sem issue.
- [Medidas: complexidade cognitiva 44](prints/sonar_depois_medidas_complexidade_cognitiva.png) · [ciclomática 52](prints/sonar_depois_medidas_complexidade_ciclomatica.png).

![parseXlsx depois da refatoração](prints/sonar_depois_codigo_parseXlsx.png)

Prints: [JaCoCo](../ferramentas/prints/jacoco_FinaryImportService.png) · [PIT (resumo)](../ferramentas/prints/pit_index.png) · [PIT (linha a linha)](../ferramentas/prints/pit_FinaryImportService.png) · [Sonar, código](prints/sonar_depois_codigo.png)

## 5. Grafos de fluxo de controle

Os grafos em [`entrega1/testes_automatizados/grafos`](../../entrega1/testes_automatizados/grafos) documentam o código **avaliado na Entrega 1**, em que `parseXlsx` tinha V(G) = 22. Eles ficam como registro histórico. Depois da refatoração, a complexidade de cada método é a da tabela da seção 3, medida pelo JaCoCo (coluna *Cxty*).

## 6. Observação de ambiente

O SonarQube não sobe com menos de 10% de disco livre, por causa de uma verificação do Elasticsearch interno. Nessa situação, use o arquivo complementar com o diretório de dados em memória (os dados se perdem ao parar o contêiner):

```bash
docker compose -f docker-compose.sonar.yml -f docker-compose.sonar.tmpfs.yml up -d
```

Como os dados ficam em memória, a cada novo contêiner é preciso gerar o token de novo e reatribuir o perfil *Sonar way extended* ao projeto: *Project Settings → Quality Profiles*.
