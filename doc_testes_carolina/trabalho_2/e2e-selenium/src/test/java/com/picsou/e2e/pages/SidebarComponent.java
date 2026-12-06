package com.picsou.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;

/**
 * Page Object da barra lateral de navegação e menu de conta (AppSidebar).
 * Encapsula a navegação entre telas e o fluxo de logout pela interface.
 */
public class SidebarComponent extends BasePage {

    private static final By LINK_METAS = By.cssSelector("a[href='/goals']");
    private static final By LINK_FAMILIA = By.cssSelector("a[href='/family']");
    private static final By BOTAO_MENU_CONTA = By.cssSelector(
        "button[aria-label='Changer de profil'], button[aria-label='Mon compte']"
    );
    private static final By ITEM_LOGOUT = By.xpath(
        "//*[@role='menuitem'][.//span[normalize-space()='Se déconnecter' or normalize-space()='Déconnexion']]"
    );

    public SidebarComponent(WebDriver driver, String baseUrl) {
        super(driver, baseUrl);
    }

    public GoalsPage irParaMetas() {
        esperarClicavel(LINK_METAS).click();
        wait.until(ExpectedConditions.urlContains("/goals"));
        return new GoalsPage(driver, baseUrl);
    }

    public FamilyDashboardPage irParaPainelFamiliar() {
        esperarClicavel(LINK_FAMILIA).click();
        wait.until(ExpectedConditions.urlContains("/family"));
        return new FamilyDashboardPage(driver, baseUrl);
    }

    public LoginPage fazerLogout() {
        esperarClicavel(BOTAO_MENU_CONTA).click();
        esperarClicavel(ITEM_LOGOUT).click();
        wait.until(ExpectedConditions.urlContains("/login"));
        return new LoginPage(driver, baseUrl);
    }
}
