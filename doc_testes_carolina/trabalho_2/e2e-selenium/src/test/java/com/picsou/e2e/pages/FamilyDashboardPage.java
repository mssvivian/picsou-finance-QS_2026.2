package com.picsou.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

/**
 * Page Object do Painel Familiar (/family).
 * Expõe somente leituras do DOM renderizado; toda asserção pertence à classe de teste.
 */
public class FamilyDashboardPage extends BasePage {

    private static final By SECAO_METAS_COMPARTILHADAS = By.xpath(
        "//h2[contains(normalize-space(.), 'Objectifs partagés')]"
    );

    public FamilyDashboardPage(WebDriver driver, String baseUrl) {
        super(driver, baseUrl);
    }

    public FamilyDashboardPage abrir() {
        navegarPara("/family");
        esperarCarregamento();
        return this;
    }

    public FamilyDashboardPage esperarCarregamento() {
        esperarVisivel(SECAO_METAS_COMPARTILHADAS);
        return this;
    }

    public FamilyDashboardPage aguardarMetaVisivel(String nomeMeta) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.tagName("main"), nomeMeta));
        return this;
    }

    public boolean possuiMetaCompartilhada(String nomeMeta) {
        WebElement main = esperarVisivel(By.tagName("main"));
        return main.getText().contains(nomeMeta);
    }

    public String obterTextoDoCardDaMeta(String nomeMeta) {
        By card = By.xpath(
            "//div[@data-slot='card' and .//*[normalize-space()='" + nomeMeta + "']]"
        );
        return esperarVisivel(card).getText();
    }
}
