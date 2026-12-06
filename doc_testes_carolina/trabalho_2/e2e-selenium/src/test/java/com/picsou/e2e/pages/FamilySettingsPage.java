package com.picsou.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/**
 * Page Object da página de configurações familiares (/settings/family).
 * Interface em francês (idioma padrão do Picsou). Encapsula a alteração do nível de compartilhamento de metas (NONE / ALL / MANUAL).
 */
public class FamilySettingsPage extends BasePage {

    private static final By BOTAO_COMPARTILHAR_TODAS_METAS = By.xpath(
        "//div[@data-slot='card' and .//*[normalize-space()='Partager des objectifs']]//button[normalize-space()='Tout partager']"
    );

    public FamilySettingsPage(WebDriver driver, String baseUrl) {
        super(driver, baseUrl);
    }

    public FamilySettingsPage abrir() {
        navegarPara("/settings/family");
        esperarVisivel(BOTAO_COMPARTILHAR_TODAS_METAS);
        return this;
    }

    public FamilySettingsPage selecionarCompartilhamentoTodasAsMetas() {
        WebElement botao = esperarClicavel(BOTAO_COMPARTILHAR_TODAS_METAS);
        botao.click();
        // Aguarda a mutação do React Query aplicar o estilo ativo (variant="default" -> bg-primary)
        wait.until(d -> {
            String classes = d.findElement(BOTAO_COMPARTILHAR_TODAS_METAS).getAttribute("class");
            return classes != null && classes.contains("bg-primary");
        });
        return this;
    }

    public boolean compartilhamentoTodasAsMetasEstaAtivo() {
        String classes = esperarVisivel(BOTAO_COMPARTILHAR_TODAS_METAS).getAttribute("class");
        return classes != null && classes.contains("bg-primary");
    }
}
