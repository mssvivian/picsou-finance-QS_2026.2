package com.picsou.system.support;

import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;

import java.util.List;

/**
 * Apaga, pela API e com a sessão do próprio navegador (cookie), as contas criadas pelo teste.
 * Assim a suíte é repetível: rodar duas vezes não acumula contas "E2E ..." no banco.
 */
public final class ApiCleanup {

    private ApiCleanup() {
    }

    /** @return quantas contas foram apagadas */
    public static long deleteAccountsNamed(WebDriver driver, List<String> names) {
        Object result = ((JavascriptExecutor) driver).executeAsyncScript(
                "const names = arguments[0]; const done = arguments[arguments.length - 1];"
                        + "fetch('/api/accounts', { credentials: 'include' })"
                        + "  .then(r => r.ok ? r.json() : [])"
                        + "  .then(list => Promise.all(list.filter(a => names.includes(a.name)).map(a =>"
                        + "     fetch('/api/accounts/' + a.id, { method: 'DELETE', credentials: 'include' }))))"
                        + "  .then(rs => done(rs.length))"
                        + "  .catch(() => done(-1));",
                names);
        return result instanceof Number n ? n.longValue() : -1;
    }

    /** Status HTTP de um GET feito de dentro do navegador (com os cookies que ele tiver). */
    public static long getStatus(WebDriver driver, String path) {
        Object result = ((JavascriptExecutor) driver).executeAsyncScript(
                "const done = arguments[arguments.length - 1];"
                        + "fetch(arguments[0], { credentials: 'include' }).then(r => done(r.status)).catch(() => done(-1));",
                path);
        return result instanceof Number n ? n.longValue() : -1;
    }
}
