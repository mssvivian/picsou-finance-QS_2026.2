package com.picsou.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/**
 * Page Object da tela de autenticação (/login).
 * Contém apenas localizadores resilientes (By.id / CSS) e ações; zero asserções.
 */
public class LoginPage extends BasePage {

    private static final By INPUT_USERNAME = By.id("username");
    private static final By INPUT_PASSWORD = By.id("password");
    private static final By BOTAO_ENTRAR = By.cssSelector("button[type='submit']");
    private static final By OPCAO_MODAL_SIDEBAR = By.cssSelector("[role='dialog'] [role='radiogroup'] button[role='radio']");
    private static final By OVERLAY_MODAL = By.cssSelector("[data-slot='dialog-overlay']");

    public LoginPage(WebDriver driver, String baseUrl) {
        super(driver, baseUrl);
    }

    public LoginPage abrir() {
        navegarPara("/login");
        fixarIdiomaFrances();
        navegarPara("/login");
        esperarVisivel(INPUT_USERNAME);
        return this;
    }

    public void preencherCredenciais(String usuario, String senha) {
        preencherCampo(INPUT_USERNAME, usuario);
        preencherCampo(INPUT_PASSWORD, senha);
    }

    public void submeterLogin() {
        esperarClicavel(BOTAO_ENTRAR).click();
        wait.until(ExpectedConditions.not(ExpectedConditions.urlContains("/login")));
        dispensarModalBoasVindasSePresente();
    }

    private void dispensarModalBoasVindasSePresente() {
        // Na primeira sessão do navegador o Picsou exibe o modal de escolha do estilo da sidebar
        try {
            WebDriverWait esperaCurta = new WebDriverWait(driver, Duration.ofSeconds(3));
            esperaCurta.until(ExpectedConditions.elementToBeClickable(OPCAO_MODAL_SIDEBAR)).click();
            wait.until(ExpectedConditions.invisibilityOfElementLocated(OVERLAY_MODAL));
        } catch (TimeoutException ignored) {
            // Modal não foi exibido nesta sessão — segue normalmente
        }
    }

    public void fazerLogin(String usuario, String senha) {
        preencherCredenciais(usuario, senha);
        submeterLogin();
    }

    public boolean estaNaTelaDeLogin() {
        esperarVisivel(INPUT_USERNAME);
        return driver.getCurrentUrl().contains("/login");
    }
}
