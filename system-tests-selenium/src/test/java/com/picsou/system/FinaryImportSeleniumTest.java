package com.picsou.system;

import com.picsou.system.pages.AccountsPage;
import com.picsou.system.pages.FinaryImportPage;
import com.picsou.system.pages.LoginPage;
import com.picsou.system.support.ApiCleanup;
import com.picsou.system.support.DriverFactory;
import com.picsou.system.support.TestConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.openqa.selenium.WebDriver;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Teste de sistema com Selenium WebDriver: RF "importar contas e transações do Finary a partir
 * do arquivo .xlsx". Responsável: Vivian Souza.
 *
 * Roda contra a aplicação real; o caminho completo é navegador → Vite/nginx → Spring →
 * FinaryImportService → PostgreSQL. Mesmos casos e planilhas da suíte Playwright
 * (frontend/e2e-system/finary-import.spec.ts), aqui com Selenium e Page Object (Aula 19).
 *
 * O login é feito uma vez para a classe: o backend limita o login a 5 tentativas a cada
 * 15 minutos (Bucket4j), então logar em cada teste esgota o limite.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Sistema (Selenium): importação de arquivo Finary")
class FinaryImportSeleniumTest {

    private static final String CONTA = "E2E Conta Finary";
    private static final String POUPANCA = "E2E Poupanca Finary";
    private static final List<String> CONTAS_DO_TESTE = List.of(CONTA, POUPANCA);

    private WebDriver driver;
    private FinaryImportPage finary;

    @BeforeAll
    void abrirNavegadorELogar() {
        assumeTrue(TestConfig.hasCredentials(),
                "Defina E2E_USERNAME e E2E_PASSWORD de um usuário da instância sob teste");
        driver = DriverFactory.chrome();
        new LoginPage(driver).open().loginAs(TestConfig.username(), TestConfig.password());
        finary = new FinaryImportPage(driver);
    }

    /** Garante o estado inicial mesmo se uma execução anterior foi interrompida. */
    @BeforeEach
    void limparAntes() {
        ApiCleanup.deleteAccountsNamed(driver, CONTAS_DO_TESTE);
    }

    @AfterEach
    void limparDepois() {
        ApiCleanup.deleteAccountsNamed(driver, CONTAS_DO_TESTE);
    }

    @AfterAll
    void fecharNavegador() {
        if (driver != null) {
            driver.quit();
        }
    }

    @Test
    @Order(1)
    @DisplayName("E2E: importa .xlsx, cria uma conta, ignora outra e a conta aparece em Comptes")
    void importaPlanilhaECriaConta() {
        // Passo 1: upload
        finary.open();
        DriverFactory.screenshot(driver, "selenium_01_passo1_upload");
        finary.upload(TestConfig.fixture("finary_e2e.xlsx"));

        // Passo 2: mapeamento. As duas contas da planilha aparecem com a contagem de transações.
        assertEquals("2 tx", finary.transactionCount(CONTA));
        assertEquals("0 tx", finary.transactionCount(POUPANCA));
        DriverFactory.screenshot(driver, "selenium_02_passo2_mapeamento");

        // A ação padrão é "Créer"; a poupança passa para "Ignorer".
        finary.skip(POUPANCA);
        DriverFactory.screenshot(driver, "selenium_03_passo2_poupanca_ignorada");
        finary.confirmImport();

        // Passo 3: resultado
        assertEquals(1, finary.resultStat("Comptes créés"));
        assertEquals(1, finary.resultStat("Comptes ignorés"));
        assertEquals(2, finary.resultStat("Transactions importées"));
        DriverFactory.screenshot(driver, "selenium_04_passo3_resultado");

        // A conta foi gravada de verdade: aparece na tela de contas; a ignorada não.
        AccountsPage contas = new AccountsPage(driver).open();
        assertTrue(contas.waitForAccount(CONTA));
        assertFalse(contas.hasAccount(POUPANCA));
        DriverFactory.screenshot(driver, "selenium_05_comptes_conta_criada");
    }

    @Test
    @Order(2)
    @DisplayName("Arquivo que não é planilha: mostra erro e não sai do passo 1")
    void arquivoInvalidoMostraErro() {
        finary.open();
        finary.upload(TestConfig.fixture("nao_e_planilha.xlsx"));

        String erro = finary.waitForError("That file isn't a valid Excel spreadsheet (.xlsx).");
        assertTrue(erro.contains("valid Excel spreadsheet"));
        assertTrue(finary.isOnUploadStep(), "deveria continuar no passo 1 (upload)");
        DriverFactory.screenshot(driver, "selenium_06_erro_arquivo_invalido");
    }
}
