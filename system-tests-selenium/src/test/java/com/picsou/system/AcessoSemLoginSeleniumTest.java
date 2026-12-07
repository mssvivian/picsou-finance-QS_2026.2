package com.picsou.system;

import com.picsou.system.pages.LoginPage;
import com.picsou.system.support.ApiCleanup;
import com.picsou.system.support.DriverFactory;
import com.picsou.system.support.TestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Teste de sistema NÃO FUNCIONAL, de segurança (autenticidade: "quem diz que é, é", Aula 14).
 * Um visitante sem sessão não chega à importação Finary nem lê dados pela API.
 *
 * Não precisa de credenciais: usa um navegador novo, sem cookies.
 */
@DisplayName("Sistema (Selenium, não funcional): acesso sem login")
class AcessoSemLoginSeleniumTest {

    private WebDriver driver;

    @BeforeEach
    void abrirNavegadorSemSessao() {
        driver = DriverFactory.chrome();
    }

    @AfterEach
    void fecharNavegador() {
        driver.quit();
    }

    @Test
    @DisplayName("Segurança: sem login, /sync?tab=finary redireciona para /login e a API responde 401/403")
    void semLoginNaoAcessaImportacao() {
        driver.get(TestConfig.baseUrl() + "/sync?tab=finary");

        new WebDriverWait(driver, Duration.ofSeconds(15)).until(d -> d.getCurrentUrl().contains("/login"));
        assertTrue(new LoginPage(driver).isDisplayed(), "a tela de login deveria aparecer");
        DriverFactory.screenshot(driver, "selenium_07_sem_login_redireciona");

        long status = ApiCleanup.getStatus(driver, "/api/accounts");
        assertTrue(Set.of(401L, 403L).contains(status), "GET /api/accounts sem sessão respondeu " + status);
    }
}
