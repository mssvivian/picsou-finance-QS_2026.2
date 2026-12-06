import os
import subprocess

# Configurações globais de estilo Graphviz
GRAPH_ATTRS = """
    rankdir=TB;
    bgcolor="transparent";
    node [fontname="Helvetica", fontsize=10, shape=box, style="rounded,filled", fillcolor="#f8fafc", color="#64748b", penwidth=1.2];
    edge [fontname="Helvetica", fontsize=9, color="#475569", penwidth=1.2, arrowsize=0.8];
"""

DOT_PREVIEW = f"""
digraph CFG_Preview {{
{GRAPH_ATTRS}

    entry [label="Entrada: preview(file, memberId)\\nLinha 60", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];
    try_block [label="Tenta abrir planilha:\\nWorkbookFactory.create(file.getInputStream())\\nLinhas 61-63", fillcolor="#f1f5f9"];
    d1 [label="IOException lançada?\\n(Arquivo corrompido?)", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    catch_err [label="catch (IOException e):\\nthrow IllegalArgumentException\\nLinha 92", fillcolor="#fee2e2", color="#dc2626"];
    process_ok [label="Processa contas e transações\\nreturn FinaryPreviewResponse\\nLinhas 65-89", fillcolor="#dcfce7", color="#16a34a"];
    
    end_err [label="Saída (Exceção)", shape=ellipse, fillcolor="#fee2e2", color="#dc2626"];
    end_ok [label="Saída (Normal)", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];

    entry -> try_block;
    try_block -> d1;
    d1 -> catch_err [label=" Corrompido [p02]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    d1 -> process_ok [label=" Válido [p01]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    catch_err -> end_err;
    process_ok -> end_ok;
}}
"""

DOT_CELL_NUMERIC = f"""
digraph CFG_CellNumeric {{
{GRAPH_ATTRS}

    entry [label="Entrada: cellNumeric(row, col)\\nLinha 281", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];
    d1 [label="cell == null?\\nLinha 283", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    ret_null_1 [label="return null;\\nLinha 283", fillcolor="#fee2e2", color="#dc2626"];
    d2 [label="cell.getCellType() == NUMERIC?\\nLinha 284", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    ret_val [label="return BigDecimal.valueOf(...)\\nLinha 285", fillcolor="#dcfce7", color="#16a34a"];
    ret_null_2 [label="return null;\\nLinha 287", fillcolor="#fee2e2", color="#dc2626"];
    
    end_node [label="Fim do Método", shape=ellipse, fillcolor="#e2e8f0", color="#475569"];

    entry -> d1;
    d1 -> ret_null_1 [label=" Sim [p01]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    d1 -> d2 [label=" Não", color="#2563eb", fontcolor="#2563eb"];
    d2 -> ret_val [label=" Sim [p03]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    d2 -> ret_null_2 [label=" Não [p02]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    
    ret_null_1 -> end_node;
    ret_null_2 -> end_node;
    ret_val -> end_node;
}}
"""

DOT_CELL_STRING = f"""
digraph CFG_CellString {{
{GRAPH_ATTRS}

    entry [label="Entrada: cellString(row, col)\\nLinha 267", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];
    d1 [label="cell == null?\\nLinha 269", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    ret_null [label="return null;\\nLinha 269", fillcolor="#fee2e2", color="#dc2626"];
    d2 [label="switch (cell.getCellType())\\nLinha 270", shape=diamond, fillcolor="#bae6fd", color="#0284c7"];
    ret_str [label="case STRING:\\nreturn cell.getStringCellValue()\\nLinha 271", fillcolor="#dcfce7", color="#16a34a"];
    ret_num [label="case NUMERIC:\\nreturn String.valueOf((long)...)\\nLinha 272", fillcolor="#fef3c7", color="#d97706"];
    ret_def [label="default:\\nreturn null;\\nLinha 273", fillcolor="#fee2e2", color="#dc2626"];

    end_node [label="Fim do Método", shape=ellipse, fillcolor="#e2e8f0", color="#475569"];

    entry -> d1;
    d1 -> ret_null [label=" Sim [p01]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    d1 -> d2 [label=" Não", color="#2563eb", fontcolor="#2563eb"];
    d2 -> ret_str [label=" case STRING [p02]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    d2 -> ret_num [label=" case NUMERIC [p03]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d2 -> ret_def [label=" default [p04]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    
    ret_null -> end_node;
    ret_str -> end_node;
    ret_num -> end_node;
    ret_def -> end_node;
}}
"""

DOT_EXECUTE_IMPORT = f"""
digraph CFG_ExecuteImport {{
{GRAPH_ATTRS}

    entry [label="Entrada: executeImport(req, memberId)\\nLinha 100", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];
    d_token [label="parsed == null?\\n(Preview expirado?)\\nLinha 102", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    throw_exp [label="throw IllegalArgumentException\\nLinha 103", fillcolor="#fee2e2", color="#dc2626"];
    end_err [label="Saída (Exceção)", shape=ellipse, fillcolor="#fee2e2", color="#dc2626"];

    init_vars [label="memberRepository.findById(memberId)\\nInicializa contadores\\nLinhas 106-121", fillcolor="#f1f5f9"];

    loop_map [label="for (mapping : req.mappings())\\nLinha 123", shape=diamond, fillcolor="#bae6fd", color="#0284c7"];
    end_loop [label="cache.remove(token)\\nreturn FinaryImportResultResponse\\nLinhas 180-184", fillcolor="#dbeafe", color="#2563eb"];
    end_ok [label="Saída (Sucesso)", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];

    d_finary_id [label="mapping.finaryId() != null?\\nLinha 125", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    use_id [label="Chave = finaryId\\nLinha 126", fillcolor="#e0e7ff", color="#4338ca"];
    use_cat_name [label="Chave = slug(cat + name)\\nLinha 127", fillcolor="#e0e7ff", color="#4338ca"];
    get_acc [label="finaryAcc = finaryByKey.get(key)\\nLinha 124", fillcolor="#f1f5f9"];
    
    d_finary_null [label="finaryAcc == null?\\n(Conta ausente no arquivo?)\\nLinha 129", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    ignore_acc [label="continue (ignora mapping)\\nLinha 129", fillcolor="#fee2e2", color="#dc2626"];

    d_action_skip [label="action == SKIP?\\nLinha 133", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    act_skip [label="accountsSkipped++; continue;\\nLinhas 134-135", fillcolor="#fef3c7", color="#d97706"];
    
    d_action_map [label="action == MAP_EXISTING?\\nLinha 136", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    act_map [label="account = findByIdAndMemberId(...)\\naccountsMapped++;\\nLinhas 137-141", fillcolor="#dcfce7", color="#16a34a"];
    
    d_action_create [label="action == CREATE_NEW?\\nLinha 142", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    act_none [label="action é null/desconhecida\\naccount permanece null!\\nLinha 131", fillcolor="#fee2e2", color="#dc2626"];

    d_color [label="newAccount.color() != null?\\nLinha 155", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    color_custom [label="Cor = det.color()\\nLinha 155", fillcolor="#e0e7ff", color="#4338ca"];
    color_default [label="Cor = defaultColorForType()\\nLinha 155", fillcolor="#e0e7ff", color="#4338ca"];
    save_acc [label="accountRepository.save(account)\\naccountsCreated++;\\nLinhas 147-160", fillcolor="#dcfce7", color="#16a34a"];

    join_action [label="account definido\\n(objeto OU null)", fillcolor="#f1f5f9"];
    d_acc_not_null [label="account != null?\\nLinha 163", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    
    do_reconstruct [label="reconstructSnapshots(...)\\nimportTransactions(...)\\nimported.add(...)\\nLinhas 165-176", fillcolor="#dcfce7", color="#16a34a"];

    entry -> d_token;
    d_token -> throw_exp [label=" Sim [p02]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    throw_exp -> end_err;
    d_token -> init_vars [label=" Não", color="#2563eb", fontcolor="#2563eb"];
    init_vars -> loop_map;

    loop_map -> end_loop [label=" Fim do loop [p01]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    end_loop -> end_ok;
    loop_map -> d_finary_id [label=" Próximo mapping", color="#2563eb", fontcolor="#2563eb"];

    d_finary_id -> use_id [label=" Sim [p03]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    d_finary_id -> use_cat_name [label=" Não [p04]", color="#2563eb", fontcolor="#2563eb", penwidth=1.6];
    use_id -> get_acc;
    use_cat_name -> get_acc;
    get_acc -> d_finary_null;

    d_finary_null -> ignore_acc [label=" Sim [p05]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    ignore_acc -> loop_map [label=" volta ao loop", color="#64748b"];
    d_finary_null -> d_action_skip [label=" Não", color="#2563eb", fontcolor="#2563eb"];

    d_action_skip -> act_skip [label=" Sim [p06]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    act_skip -> loop_map [label=" volta ao loop", color="#64748b"];

    d_action_skip -> d_action_map [label=" Não", color="#2563eb", fontcolor="#2563eb"];
    d_action_map -> act_map [label=" Sim [p07]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    act_map -> join_action;

    d_action_map -> d_action_create [label=" Não", color="#2563eb", fontcolor="#2563eb"];
    d_action_create -> act_none [label=" Não (action null) [p10]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    act_none -> join_action;

    d_action_create -> d_color [label=" Sim", color="#16a34a", fontcolor="#16a34a"];
    d_color -> color_custom [label=" Sim [p08]", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    d_color -> color_default [label=" Não [p09]", color="#2563eb", fontcolor="#2563eb", penwidth=1.6];
    color_custom -> save_acc;
    color_default -> save_acc;
    save_acc -> join_action;

    join_action -> d_acc_not_null;
    d_acc_not_null -> do_reconstruct [label=" Sim", color="#16a34a", fontcolor="#16a34a", penwidth=1.6];
    d_acc_not_null -> loop_map [label=" Não", color="#dc2626", fontcolor="#dc2626"];
    do_reconstruct -> loop_map [label=" próximo item", color="#64748b"];
}}
"""

DOT_PARSE_XLSX = f"""
digraph CFG_ParseXlsx {{
{GRAPH_ATTRS}

    entry [label="Entrada: parseXlsx(workbook)\\nLinha 192", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];
    init [label="accounts = new ArrayList()\\ntransactions = new ArrayList()\\nLinhas 193-194", fillcolor="#f1f5f9"];
    
    // --- PARTE 1: CONTAS ---
    loop_cat [label="for (categoryName : KNOWN_CATEGORIES)\\nLinha 197", shape=diamond, fillcolor="#bae6fd", color="#0284c7"];
    d_sheet_null [label="sheet == null?\\nLinha 199", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    sheet_absent [label="Aba não existe (continue)\\nLinha 199", fillcolor="#fee2e2", color="#dc2626"];
    
    loop_rows [label="for (i = 1; i <= sheet.getLastRowNum(); i++)\\nLinha 201", shape=diamond, fillcolor="#bae6fd", color="#0284c7"];
    empty_sheet [label="Aba só com cabeçalho", fillcolor="#fee2e2", color="#dc2626"];
    
    d_row_null [label="row == null?\\nLinha 203", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    row_absent [label="Linha nula (continue)\\nLinha 203", fillcolor="#fee2e2", color="#dc2626"];
    
    try_acc [label="try: leitura colunas 0..3\\nLinhas 205-210", fillcolor="#f1f5f9"];
    catch_acc [label="catch (Exception e):\\nlog.warn(malformed)\\nLinha 221", fillcolor="#fee2e2", color="#dc2626"];
    
    d_acc_name_null [label="name == null?\\nLinha 211", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    skip_acc_name_null [label="Descarta conta sem nome", fillcolor="#fee2e2", color="#dc2626"];

    d_acc_name_blank [label="name.isBlank()?\\nLinha 211", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    skip_acc_name_blank [label="Descarta conta com nome branco", fillcolor="#fee2e2", color="#dc2626"];

    d_acc_bal_null [label="balance == null?\\nLinha 211", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    skip_acc_bal_null [label="Descarta saldo não-numérico", fillcolor="#fee2e2", color="#dc2626"];

    d_acc_inst_null [label="institution == null?\\nLinha 214", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    inst_empty [label="institution = ''", fillcolor="#e0e7ff", color="#4338ca"];
    inst_val [label="institution = institution.trim()", fillcolor="#f1f5f9"];

    d_acc_curr_null [label="currency == null?\\nLinha 217", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    curr_eur [label="currency = 'EUR'", fillcolor="#e0e7ff", color="#4338ca"];
    curr_val [label="currency = currency.trim()", fillcolor="#f1f5f9"];

    add_acc [label="accounts.add(ParsedFinaryAccount)\\nLinhas 212-218", fillcolor="#dcfce7", color="#16a34a"];

    // --- PARTE 2: TRANSAÇÕES ---
    tx_sheet_check [label="txSheet = getSheet('Transactions')\\ntxSheet != null?\\nLinhas 227-228", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    tx_absent [label="Sem aba Transactions\\nLinha 228", fillcolor="#fee2e2", color="#dc2626"];
    
    loop_tx_rows [label="for (i = 1; i <= txSheet.getLastRowNum(); i++)\\nLinha 229", shape=diamond, fillcolor="#bae6fd", color="#0284c7"];
    empty_tx_sheet [label="Aba Transactions só cabeçalho", fillcolor="#fee2e2", color="#dc2626"];

    d_tx_row_null [label="row == null?\\nLinha 231", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    tx_row_absent [label="Linha tx nula (continue)\\nLinha 231", fillcolor="#fee2e2", color="#dc2626"];

    try_tx [label="try: leitura colunas 0..7\\nLinhas 233-242", fillcolor="#f1f5f9"];
    catch_date [label="catch (DateTimeParseException):\\nlog.warn(unparseable date)\\nLinha 256", fillcolor="#fee2e2", color="#dc2626"];
    catch_tx_err [label="catch (Exception e):\\nlog.warn(malformed tx)\\nLinha 258", fillcolor="#fee2e2", color="#dc2626"];

    d_tx_date_null [label="dateStr == null?\\nLinha 243", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    skip_tx_date [label="Descarta tx sem data", fillcolor="#fee2e2", color="#dc2626"];

    d_tx_amt_null [label="amount == null?\\nLinha 243", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    skip_tx_amt [label="Descarta tx sem valor", fillcolor="#fee2e2", color="#dc2626"];

    d_tx_acc_null [label="accountName == null?\\nLinha 243", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    skip_tx_acc [label="Descarta tx sem conta", fillcolor="#fee2e2", color="#dc2626"];

    d_tx_name_null [label="name == null?\\nLinha 248", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    tx_name_empty [label="description = ''", fillcolor="#e0e7ff", color="#4338ca"];
    tx_name_val [label="description = name.trim()", fillcolor="#f1f5f9"];

    d_tx_type_null [label="type == null?\\nLinha 250", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    tx_type_empty [label="type = ''", fillcolor="#e0e7ff", color="#4338ca"];
    tx_type_val [label="type = type.trim()", fillcolor="#f1f5f9"];

    d_tx_cat_null [label="category == null?\\nLinha 251", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    tx_cat_empty [label="category = ''", fillcolor="#e0e7ff", color="#4338ca"];
    tx_cat_val [label="category = category.trim()", fillcolor="#f1f5f9"];

    d_tx_curr_null [label="currency == null?\\nLinha 252", shape=diamond, fillcolor="#fef08a", color="#ca8a04"];
    tx_curr_eur [label="currency = 'EUR'", fillcolor="#e0e7ff", color="#4338ca"];
    tx_curr_val [label="currency = currency.trim()", fillcolor="#f1f5f9"];

    add_tx [label="transactions.add(ParsedFinaryTransaction)\\nLinhas 245-253", fillcolor="#dcfce7", color="#16a34a"];

    wb_close [label="workbook.close()\\nreturn ParsedFinaryData\\nLinhas 263-264", fillcolor="#dbeafe", color="#2563eb"];
    end_ok [label="Fim com Sucesso", shape=ellipse, fillcolor="#dcfce7", color="#16a34a"];

    // Fluxo Contas
    entry -> init -> loop_cat;
    loop_cat -> d_sheet_null [label=" Próxima cat", color="#2563eb"];
    loop_cat -> tx_sheet_check [label=" Fim das abas", color="#16a34a", penwidth=1.6];

    d_sheet_null -> sheet_absent [label=" Sim [p02]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    sheet_absent -> loop_cat;
    d_sheet_null -> loop_rows [label=" Não", color="#16a34a"];

    loop_rows -> empty_sheet [label=" Sem linhas [p03]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    empty_sheet -> loop_cat;
    loop_rows -> d_row_null [label=" Linha i", color="#2563eb"];

    d_row_null -> row_absent [label=" Sim [p04]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    row_absent -> loop_rows;
    d_row_null -> try_acc [label=" Não", color="#2563eb"];

    try_acc -> catch_acc [label=" Erro [p10]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    catch_acc -> loop_rows;
    try_acc -> d_acc_name_null [label=" OK", color="#16a34a"];

    d_acc_name_null -> skip_acc_name_null [label=" Sim [p05]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    skip_acc_name_null -> loop_rows;
    d_acc_name_null -> d_acc_name_blank [label=" Não", color="#16a34a"];

    d_acc_name_blank -> skip_acc_name_blank [label=" Sim [p06]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    skip_acc_name_blank -> loop_rows;
    d_acc_name_blank -> d_acc_bal_null [label=" Não", color="#16a34a"];

    d_acc_bal_null -> skip_acc_bal_null [label=" Sim [p07]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    skip_acc_bal_null -> loop_rows;
    d_acc_bal_null -> d_acc_inst_null [label=" Não", color="#16a34a"];

    d_acc_inst_null -> inst_empty [label=" Sim [p08]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d_acc_inst_null -> inst_val [label=" Não", color="#16a34a"];
    inst_empty -> d_acc_curr_null;
    inst_val -> d_acc_curr_null;

    d_acc_curr_null -> curr_eur [label=" Sim [p09]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d_acc_curr_null -> curr_val [label=" Não", color="#16a34a"];
    curr_eur -> add_acc;
    curr_val -> add_acc;
    add_acc -> loop_rows [label=" add [p01]", color="#16a34a"];

    // Fluxo Transações
    tx_sheet_check -> tx_absent [label=" Não [p11]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    tx_absent -> wb_close;
    tx_sheet_check -> loop_tx_rows [label=" Sim", color="#16a34a"];

    loop_tx_rows -> empty_tx_sheet [label=" Sem linhas [p12]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    empty_tx_sheet -> wb_close;
    loop_tx_rows -> d_tx_row_null [label=" Linha i", color="#2563eb"];

    d_tx_row_null -> tx_row_absent [label=" Sim [p13]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    tx_row_absent -> loop_tx_rows;
    d_tx_row_null -> try_tx [label=" Não", color="#2563eb"];

    try_tx -> catch_date [label=" Data inválida [p21]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    catch_date -> loop_tx_rows;
    try_tx -> catch_tx_err [label=" Erro geral [p22]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    catch_tx_err -> loop_tx_rows;
    try_tx -> d_tx_date_null [label=" OK", color="#16a34a"];

    d_tx_date_null -> skip_tx_date [label=" Sim [p14]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    skip_tx_date -> loop_tx_rows;
    d_tx_date_null -> d_tx_amt_null [label=" Não", color="#16a34a"];

    d_tx_amt_null -> skip_tx_amt [label=" Sim [p15]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    skip_tx_amt -> loop_tx_rows;
    d_tx_amt_null -> d_tx_acc_null [label=" Não", color="#16a34a"];

    d_tx_acc_null -> skip_tx_acc [label=" Sim [p16]", color="#dc2626", fontcolor="#dc2626", penwidth=1.6];
    skip_tx_acc -> loop_tx_rows;
    d_tx_acc_null -> d_tx_name_null [label=" Não", color="#16a34a"];

    d_tx_name_null -> tx_name_empty [label=" Sim [p17]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d_tx_name_null -> tx_name_val [label=" Não", color="#16a34a"];
    tx_name_empty -> d_tx_type_null;
    tx_name_val -> d_tx_type_null;

    d_tx_type_null -> tx_type_empty [label=" Sim [p18]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d_tx_type_null -> tx_type_val [label=" Não", color="#16a34a"];
    tx_type_empty -> d_tx_cat_null;
    tx_type_val -> d_tx_cat_null;

    d_tx_cat_null -> tx_cat_empty [label=" Sim [p19]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d_tx_cat_null -> tx_cat_val [label=" Não", color="#16a34a"];
    tx_cat_empty -> d_tx_curr_null;
    tx_cat_val -> d_tx_curr_null;

    d_tx_curr_null -> tx_curr_eur [label=" Sim [p20]", color="#d97706", fontcolor="#d97706", penwidth=1.6];
    d_tx_curr_null -> tx_curr_val [label=" Não", color="#16a34a"];
    tx_curr_eur -> add_tx;
    tx_curr_val -> add_tx;
    add_tx -> loop_tx_rows [label=" add [p01]", color="#16a34a"];

    wb_close -> end_ok;
}}
"""

DIAGRAMS = {
    "cfg_preview.dot": DOT_PREVIEW,
    "cfg_cellNumeric.dot": DOT_CELL_NUMERIC,
    "cfg_cellString.dot": DOT_CELL_STRING,
    "cfg_executeImport.dot": DOT_EXECUTE_IMPORT,
    "cfg_parseXlsx.dot": DOT_PARSE_XLSX
}

# Gera os grafos de fluxo de controle (CFG) em ./grafos, ao lado deste script.
# Uso: python3 generate_cfgs.py   (requer Graphviz: sudo apt install graphviz)
target_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "grafos")
os.makedirs(target_dir, exist_ok=True)

for filename, content in DIAGRAMS.items():
    dot_path = os.path.join(target_dir, filename)
    with open(dot_path, "w", encoding="utf-8") as f:
        f.write(content.strip())
    
    png_name = filename.replace(".dot", ".png")
    png_path = os.path.join(target_dir, png_name)
    
    subprocess.run(["dot", "-Tpng", "-Gdpi=150", dot_path, "-o", png_path], check=True)
    print(f"Gerado alinhado com o Java: {png_name}")
