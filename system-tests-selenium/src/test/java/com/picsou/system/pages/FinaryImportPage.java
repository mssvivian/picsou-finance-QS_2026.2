package com.picsou.system.pages;

import com.picsou.system.support.TestConfig;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.nio.file.Path;

/**
 * Page Object do assistente de importação de arquivo Finary (/sync?tab=finary):
 * passo 1 (upload), passo 2 (mapeamento das contas) e passo 3 (resultado).
 */
public class FinaryImportPage extends BasePage {

    private static final String UPLOAD_TITLE = "Importer un fichier Finary (.xlsx)";
    private static final By FILE_INPUT = By.cssSelector("input[type='file'][accept='.xlsx']");
    private static final By IMPORT_BUTTON = By.xpath("//button[normalize-space(.)='Importer']");

    public FinaryImportPage(WebDriver driver) {
        super(driver);
    }

    public FinaryImportPage open() {
        driver.get(TestConfig.baseUrl() + "/sync?tab=finary");
        visible(exactText("p", UPLOAD_TITLE));
        return this;
    }

    // ---- passo 1 ----

    /**
     * Envia a planilha pelo input de arquivo (oculto na tela; o botão "Importer un fichier"
     * só o aciona). O sendKeys com o caminho absoluto é a forma padrão de upload no Selenium.
     */
    public void upload(Path file) {
        driver.findElement(FILE_INPUT).sendKeys(file.toString());
    }

    public boolean isOnUploadStep() {
        return !driver.findElements(exactText("p", UPLOAD_TITLE)).isEmpty();
    }

    public String waitForError(String message) {
        return visible(By.xpath("//*[contains(normalize-space(.), " + xpathLiteral(message) + ")]"
                + "[not(*[contains(normalize-space(.), " + xpathLiteral(message) + ")])]")).getText();
    }

    // ---- passo 2 ----

    /** Cartão de mapeamento da conta Finary (tem o nome da conta e o botão "Ignorer"). */
    public WebElement mappingCard(String finaryName) {
        return visible(By.xpath("//*[@data-slot='card']"
                + "[.//p[normalize-space(.)=" + xpathLiteral(finaryName) + "]]"
                + "[.//button[normalize-space(.)='Ignorer']]"));
    }

    public String transactionCount(String finaryName) {
        return mappingCard(finaryName).findElement(By.xpath(".//p[contains(., ' tx')]")).getText();
    }

    public void skip(String finaryName) {
        WebElement button = mappingCard(finaryName).findElement(By.xpath(".//button[normalize-space(.)='Ignorer']"));
        button.click();
    }

    public void confirmImport() {
        clickable(IMPORT_BUTTON).click();
    }

    // ---- passo 3 ----

    /** Valor numérico de um indicador do resultado, por exemplo "Comptes créés". */
    public int resultStat(String label) {
        WebElement labelEl = visible(exactText("p", label));
        WebElement value = labelEl.findElement(By.xpath("preceding-sibling::p[1]"));
        wait.until(ExpectedConditions.visibilityOf(value));
        return Integer.parseInt(value.getText().trim());
    }
}
