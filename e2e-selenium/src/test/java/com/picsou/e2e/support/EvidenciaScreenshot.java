package com.picsou.e2e.support;

import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Utilitário de captura de evidências visuais (PNG) durante a execução E2E.
 */
public final class EvidenciaScreenshot {

    private static final Path DIR = Path.of("target", "evidencias");

    private EvidenciaScreenshot() {}

    public static Path capturar(WebDriver driver, String nomeArquivo) {
        try {
            Files.createDirectories(DIR);
            Path destino = DIR.resolve(nomeArquivo.endsWith(".png") ? nomeArquivo : nomeArquivo + ".png");
            byte[] png = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
            Files.write(destino, png);
            return destino;
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao salvar screenshot de evidência: " + nomeArquivo, e);
        }
    }
}
