package com.picsou.e2e.tests;

/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho Prático — Entrega 2
 *  Teste de Sistema E2E com Selenium WebDriver + Page Object Model (POM)
 * ----------------------------------------------------------------------------
 *  Autora:    Carolina Falcão
 *  Cenário:   Criação e compartilhamento de meta familiar (espelho automatizado
 *             do caso manual TestLink dd-4 da Entrega 1)
 * ----------------------------------------------------------------------------
 *  Boas práticas aplicadas (Aulas 14 e 19):
 *  - Isolamento de sessão: WebDriver criado no @BeforeEach e fechado no @AfterEach
 *  - Page Object Model estrito: asserções exclusivamente nesta classe de teste
 *  - Sincronização: somente Explicit Waits (WebDriverWait), zero Thread.sleep()
 *  - Localizadores resilientes: By.id, CSS e aria-label; zero XPath absoluto
 * ============================================================================
 */

import com.picsou.e2e.pages.FamilyDashboardPage;
import com.picsou.e2e.pages.FamilySettingsPage;
import com.picsou.e2e.pages.GoalsPage;
import com.picsou.e2e.pages.LoginPage;
import com.picsou.e2e.pages.SidebarComponent;
import com.picsou.e2e.support.DriverFactory;
import com.picsou.e2e.support.EvidenciaScreenshot;
import com.picsou.e2e.support.PicsouApiFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebDriver;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CompartilhamentoMetaFamiliarE2ETest {

    private static final String BASE_URL = System.getProperty("base.url", "http://localhost:8080");
    private static final String ADMIN_USER = System.getProperty("e2e.admin.user", "carolina");
    private static final String ADMIN_PASS = System.getProperty("e2e.admin.pass", "Carolina@2026!");
    private static final String ADMIN_DISPLAY_NAME = "Carolina";
    private static final String MEMBER_DISPLAY_NAME = "Ana Familia";
    private static final String MEMBER_USER = System.getProperty("e2e.member.user", "ana.familia");
    private static final String MEMBER_PASS = System.getProperty("e2e.member.pass", "AnaFamilia@2026!");

    private WebDriver driver;

    @BeforeAll
    static void prepararAmbienteEPreCondicoes() {
        new PicsouApiFixture(BASE_URL).prepararCenarioFamiliar(
            ADMIN_USER,
            ADMIN_PASS,
            ADMIN_DISPLAY_NAME,
            MEMBER_DISPLAY_NAME,
            MEMBER_PASS
        );
    }

    @BeforeEach
    void iniciarNavegador() {
        driver = DriverFactory.criarChrome();
    }

    @AfterEach
    void encerrarNavegador() {
        if (driver != null) {
            driver.quit();
        }
    }

    @Test
    void criarMetaECompartilharComoAll_deveExibirMetaNoPainelFamiliarDoOutroMembro() {
        String nomeMeta = "Reserva Familiar E2E " + (Instant.now().getEpochSecond() % 100000);
        String valorAlvo = "25000";
        // Formato fr-FR (jj/mm/aa). O componente DateInput expande automaticamente anos de 2 dígitos (28 -> 2028) ao digitar
        String prazo = "12/12/28";

        // 1. Login como administradora (Carolina)
        LoginPage loginPage = new LoginPage(driver, BASE_URL).abrir();
        loginPage.preencherCredenciais(ADMIN_USER, ADMIN_PASS);
        EvidenciaScreenshot.capturar(driver, "01_login_admin.png");
        loginPage.submeterLogin();

        // 2. Navegação para Metas e criação da nova meta vinculada à conta
        SidebarComponent sidebar = new SidebarComponent(driver, BASE_URL);
        GoalsPage goalsPage = sidebar.irParaMetas();
        goalsPage.abrirFormularioNovaMeta()
            .preencherNovaMeta(nomeMeta, valorAlvo, prazo);
        EvidenciaScreenshot.capturar(driver, "02_formulario_nova_meta.png");
        goalsPage.salvarMeta(nomeMeta);
        EvidenciaScreenshot.capturar(driver, "03_meta_criada_na_lista.png");

        assertTrue(
            goalsPage.contemMetaComNome(nomeMeta),
            "A meta recém-criada deveria aparecer na listagem de metas da administradora"
        );

        // 3. Configuração do compartilhamento de metas como ALL (/settings/family)
        FamilySettingsPage settingsPage = new FamilySettingsPage(driver, BASE_URL)
            .abrir()
            .selecionarCompartilhamentoTodasAsMetas();
        EvidenciaScreenshot.capturar(driver, "04_compartilhamento_metas_all.png");

        assertTrue(
            settingsPage.compartilhamentoTodasAsMetasEstaAtivo(),
            "O botão 'Tout partager' de metas deveria permanecer ativo após salvar"
        );

        // 4. Logout da administradora pela interface
        LoginPage loginAposLogout = sidebar.fazerLogout();
        assertTrue(
            loginAposLogout.estaNaTelaDeLogin(),
            "Após o logout, a aplicação deveria redirecionar para /login"
        );

        // 5. Login como segundo membro da família (Ana Familia)
        loginAposLogout.preencherCredenciais(MEMBER_USER, MEMBER_PASS);
        EvidenciaScreenshot.capturar(driver, "05_login_membro_familia.png");
        loginAposLogout.submeterLogin();

        // 6. Acesso ao Painel Familiar (/family) e validação da visibilidade da meta
        FamilyDashboardPage familyDashboardPage = new SidebarComponent(driver, BASE_URL)
            .irParaPainelFamiliar()
            .esperarCarregamento()
            .aguardarMetaVisivel(nomeMeta);
        EvidenciaScreenshot.capturar(driver, "06_painel_familiar_meta_visivel.png");

        assertTrue(
            familyDashboardPage.possuiMetaCompartilhada(nomeMeta),
            "A meta compartilhada deveria estar visível no painel familiar do segundo membro"
        );

        String textoCard = familyDashboardPage.obterTextoDoCardDaMeta(nomeMeta);
        assertTrue(
            textoCard.contains(ADMIN_DISPLAY_NAME),
            "O card da meta deveria identificar a proprietária '" + ADMIN_DISPLAY_NAME + "', mas exibiu: " + textoCard
        );
        assertTrue(
            textoCard.contains("25") && textoCard.contains("000"),
            "O card da meta deveria exibir o valor alvo de 25 000,00 €, mas exibiu: " + textoCard
        );
    }
}
