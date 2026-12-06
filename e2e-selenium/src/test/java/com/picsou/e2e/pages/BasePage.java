package com.picsou.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/**
 * Classe base dos Page Objects (POM).
 * Regra da disciplina (COS482): nenhuma asserção em Page Objects; sincronização
 * exclusiva via Explicit Waits (WebDriverWait), sem Thread.sleep() nem Implicit Wait.
 */
public abstract class BasePage {

    protected final WebDriver driver;
    protected final WebDriverWait wait;
    protected final String baseUrl;

    protected BasePage(WebDriver driver, String baseUrl) {
        this.driver = driver;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.wait = new WebDriverWait(driver, Duration.ofSeconds(15));
    }

    protected void navegarPara(String caminho) {
        driver.get(baseUrl + caminho);
    }

    protected void fixarIdiomaFrances() {
        ((JavascriptExecutor) driver).executeScript("window.localStorage.setItem('picsou-locale', 'fr');");
    }

    protected WebElement esperarVisivel(By localizador) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(localizador));
    }

    protected WebElement esperarClicavel(By localizador) {
        return wait.until(ExpectedConditions.elementToBeClickable(localizador));
    }

    protected void preencherCampo(By localizador, String valor) {
        WebElement campo = esperarVisivel(localizador);
        campo.clear();
        campo.sendKeys(valor);
    }
}
