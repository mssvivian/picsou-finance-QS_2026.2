package com.picsou.system.support;

import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Cria o WebDriver. Não há caminho de chromedriver configurado: desde o Selenium 4.6 o
 * Selenium Manager encontra (ou baixa) o navegador e o driver sozinho (Aula 19, slide 9).
 */
public final class DriverFactory {

    private DriverFactory() {
    }

    public static WebDriver chrome() {
        ChromeOptions options = new ChromeOptions();
        if (TestConfig.headless()) {
            options.addArguments("--headless=new");
        }
        options.addArguments("--window-size=1440,1000", "--lang=fr-FR");
        // O dev server do Vite usa certificado autoassinado em https://localhost:5173.
        options.setAcceptInsecureCerts(true);
        return new ChromeDriver(options);
    }

    /** Salva um print da página em target/screenshots/&lt;nome&gt;.png. */
    public static Path screenshot(WebDriver driver, String name) {
        try {
            Path dir = TestConfig.screenshotDir();
            Files.createDirectories(dir);
            Path target = dir.resolve(name + ".png");
            Path tmp = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE).toPath();
            Files.copy(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
