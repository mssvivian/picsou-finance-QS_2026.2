package com.picsou.system.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/**
 * Base dos Page Objects (Aula 19): guarda o driver e a espera explícita. Nenhum teste usa
 * Thread.sleep; toda sincronização é por WebDriverWait + ExpectedConditions.
 */
public abstract class BasePage {

    protected final WebDriver driver;
    protected final WebDriverWait wait;

    protected BasePage(WebDriver driver) {
        this.driver = driver;
        this.wait = new WebDriverWait(driver, Duration.ofSeconds(15));
    }

    protected WebElement visible(By locator) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    protected WebElement clickable(By locator) {
        return wait.until(ExpectedConditions.elementToBeClickable(locator));
    }

    /** XPath para um elemento cujo texto normalizado é exatamente {@code text}. */
    protected static By exactText(String tag, String text) {
        return By.xpath("//" + tag + "[normalize-space(.)=" + xpathLiteral(text) + "]");
    }

    /** Escapa um texto para uso como literal XPath (aceita aspas simples, como em "That file isn't"). */
    protected static String xpathLiteral(String text) {
        if (!text.contains("'")) {
            return "'" + text + "'";
        }
        return "concat('" + text.replace("'", "', \"'\", '") + "')";
    }
}
