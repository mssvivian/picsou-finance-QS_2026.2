# ISO/IEC 25010:2023 — empréstimos

Proposta para a seção 10 do relatório. A escala comum sugerida pelo grupo descreve prioridade do comportamento desejado. Nível 1 é impacto limitado com alternativa simples. Nível 2 é impacto secundário ou esforço adicional. Nível 3 é requisito importante para um fluxo frequente. Nível 4 é critério crítico para um fluxo essencial, correção monetária ou proteção de dados. N/A requer justificar o escopo excluído. Os níveis abaixo seguem a proposta de escala para consolidação.

| Característica | Nível e justificativa | Medida proposta e evidência disponível |
| --- | --- | --- |
| Adequação funcional | **4**. Erros no cronograma alteram o valor devido. | O capital acumulado deve igualar o principal com precisão de centavos. Editar 1.200 para 1.500 num contrato automático de três meses sem encargos deve mudar as parcelas de 400 para 500. O E2E verifica esse fluxo. A reprodução opt-in da issue #4 cobre o limite de arredondamento. |
| Eficiência de desempenho | **3**. O cronograma integra o fluxo de edição. | Sob carga de referência de um usuário, 100 consultas de um contrato de 360 meses devem alcançar P95 ≤ 2 s com até 1 falha. Medição pendente. |
| Compatibilidade | **2**. A consulta depende dos parâmetros do contrato registrados no próprio produto. | Ao consultar o mesmo contrato pelo frontend e pela API, conferir a mesma quantidade e valor de parcelas. |
| Capacidade de interação | **3**. O usuário precisa reconhecer a parcela calculada e conseguir editar os campos do contrato. | Pelo menos 18 de 20 tarefas concluídas sem ajuda, com mediana de até três minutos e identificação do novo valor de parcela. Medição com usuários pendente. |
| Confiabilidade | **3**. Os parâmetros da edição precisam sobreviver a uma nova consulta. | Após salvar e recarregar a conta, conferir o mesmo identificador, as três parcelas recalculadas e o saldo final zero. Verificado no E2E para o contrato de referência. |
| Segurança | **4**. O cronograma contém dados financeiros privados. | Nenhuma leitura ou alteração por outro membro fora das permissões do produto. O teste de integração verifica a recusa da leitura no serviço. A matriz completa de permissões e escritas segue pendente. |
| Manutenibilidade | **3**. A evolução das regras precisa de regressão automatizada. | Pelo menos 80% de ramos no critério estrutural adotado e 80% de mutação em `LoanAmortizationService`. Ver [resultados](README.md#evidências-para-o-relatório). |
| Flexibilidade | **2**. O cálculo deve preservar os valores nos ambientes de instalação suportados. | Conferir o mesmo cronograma para o mesmo contrato em duas instalações suportadas. |
| Segurança operacional (*safety*) | **N/A**. O fluxo analisa contratos financeiros pessoais e não controla operações físicas. | Revisar a aplicabilidade se o escopo passar a envolver riscos físicos. |
