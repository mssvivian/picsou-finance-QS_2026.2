package com.picsou.system.pages;

import com.picsou.system.support.TestConfig;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/** Page Object da tela de contas (/accounts, "Comptes"). */
public class AccountsPage extends BasePage {

    public AccountsPage(WebDriver driver) {
        super(driver);
    }

    public AccountsPage open() {
        driver.get(TestConfig.baseUrl() + "/accounts");
        wait.until(d -> d.getCurrentUrl().contains("/accounts"));
        return this;
    }

    /** Espera a conta aparecer e rola a página até ela (para o print mostrar a conta). */
    public boolean waitForAccount(String name) {
        WebElement account = visible(textLocator(name));
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block: 'center'});", account);
        return account.isDisplayed();
    }

    public boolean hasAccount(String name) {
        return !driver.findElements(textLocator(name)).isEmpty();
    }

    private static By textLocator(String name) {
        return By.xpath("//*[normalize-space(text())=" + xpathLiteral(name) + "]");
    }
}
