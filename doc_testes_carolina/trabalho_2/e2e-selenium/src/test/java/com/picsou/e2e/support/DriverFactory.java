package com.picsou.e2e.support;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

/**
 * Fábrica de instâncias WebDriver com isolamento de sessão e sem Implicit Wait
 * (apenas Explicit Waits via WebDriverWait nos Page Objects — COS482 Aula 19).
 */
public final class DriverFactory {

    private DriverFactory() {}

    public static WebDriver criarChrome() {
        boolean headless = Boolean.parseBoolean(System.getProperty("headless", "true"));

        ChromeOptions options = new ChromeOptions();
        if (headless) {
            options.addArguments("--headless=new");
        }
        options.addArguments(
            "--no-sandbox",
            "--disable-dev-shm-usage",
            "--disable-gpu",
            "--window-size=1440,1000",
            "--lang=fr-FR"
        );
        options.setAcceptInsecureCerts(true);

        // Selenium Manager resolve automaticamente o ChromeDriver compatível com o Chrome instalado
        return new ChromeDriver(options);
    }
}
