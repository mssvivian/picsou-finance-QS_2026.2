package com.picsou.system.pages;

import com.picsou.system.support.DriverFactory;
import com.picsou.system.support.TestConfig;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;

/** Page Object da tela /login. */
public class LoginPage extends BasePage {

    private static final By USERNAME = By.id("username");
    private static final By PASSWORD = By.id("password");
    private static final By SUBMIT = By.cssSelector("button[type='submit']");
    private static final By ERROR = By.cssSelector("p[role='alert']");

    public LoginPage(WebDriver driver) {
        super(driver);
    }

    /**
     * Abre /login com a interface em francês e com o modal de primeiro acesso ("Choisis le
     * style de ta sidebar") marcado como já visto, como faria um usuário que já o dispensou.
     * As chaves são as mesmas usadas pela suíte Playwright (e2e-system/auth.setup.ts).
     */
    public LoginPage open() {
        driver.get(TestConfig.baseUrl() + "/login");
        ((JavascriptExecutor) driver).executeScript(
                "localStorage.setItem('picsou-locale', 'fr');"
                        + "localStorage.setItem('picsou-app', JSON.stringify({"
                        + "  state: { hasSeenSidebarStylePrompt: true, sidebarStyle: 'current' }, version: 0 }));");
        driver.navigate().refresh();
        visible(USERNAME);
        return this;
    }

    public void loginAs(String username, String password) {
        visible(USERNAME).sendKeys(username);
        visible(PASSWORD).sendKeys(password);
        clickable(SUBMIT).click();
        try {
            // Sai do login (sucesso) ou aparece a mensagem de erro do formulário.
            wait.until(d -> !d.getCurrentUrl().contains("/login") || !d.findElements(ERROR).isEmpty());
        } catch (TimeoutException e) {
            DriverFactory.screenshot(driver, "selenium_erro_login");
            throw new IllegalStateException("Login não concluiu; URL atual: " + driver.getCurrentUrl()
                    + " (print em target/screenshots/selenium_erro_login.png)", e);
        }
        if (!driver.findElements(ERROR).isEmpty()) {
            DriverFactory.screenshot(driver, "selenium_erro_login");
            throw new IllegalStateException("Login recusado pela aplicação: " + driver.findElement(ERROR).getText());
        }
    }

    public boolean isDisplayed() {
        return driver.getCurrentUrl().contains("/login") && !driver.findElements(USERNAME).isEmpty();
    }
}
