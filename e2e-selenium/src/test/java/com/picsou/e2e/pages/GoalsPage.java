package com.picsou.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

/**
 * Page Object da página de gestão de metas (/goals).
 * Utiliza seletores By.id no formulário de criação e Explicit Waits para o diálogo.
 */
public class GoalsPage extends BasePage {

    private static final By BOTAO_NOVA_META = By.xpath(
        "//button[contains(normalize-space(.), 'New goal') or contains(normalize-space(.), 'New Goal')]"
    );
    private static final By DIALOGO_FORM = By.cssSelector("[role='dialog'] form");
    private static final By INPUT_NOME = By.id("goal-name");
    private static final By INPUT_ALVO = By.id("goal-target");
    private static final By INPUT_PRAZO = By.id("goal-deadline");
    private static final By PRIMEIRO_CHECKBOX_CONTA = By.cssSelector("[role='dialog'] input[type='checkbox']");
    private static final By BOTAO_SALVAR = By.cssSelector("[role='dialog'] button[type='submit']");

    public GoalsPage(WebDriver driver, String baseUrl) {
        super(driver, baseUrl);
    }

    public GoalsPage abrir() {
        navegarPara("/goals");
        esperarClicavel(BOTAO_NOVA_META);
        return this;
    }

    public GoalsPage abrirFormularioNovaMeta() {
        esperarClicavel(BOTAO_NOVA_META).click();
        esperarVisivel(DIALOGO_FORM);
        return this;
    }

    public GoalsPage preencherNovaMeta(String nome, String valorAlvo, String prazoDdMmYyyy) {
        preencherCampo(INPUT_NOME, nome);
        preencherCampo(INPUT_ALVO, valorAlvo);
        preencherCampo(INPUT_PRAZO, prazoDdMmYyyy);

        WebElement checkboxConta = esperarClicavel(PRIMEIRO_CHECKBOX_CONTA);
        if (!checkboxConta.isSelected()) {
            checkboxConta.click();
        }
        return this;
    }

    public GoalsPage salvarMeta(String nomeEsperadoNaLista) {
        esperarClicavel(BOTAO_SALVAR).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(DIALOGO_FORM));
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.tagName("main"), nomeEsperadoNaLista));
        return this;
    }

    public boolean contemMetaComNome(String nomeMeta) {
        WebElement main = esperarVisivel(By.tagName("main"));
        return main.getText().contains(nomeMeta);
    }
}
