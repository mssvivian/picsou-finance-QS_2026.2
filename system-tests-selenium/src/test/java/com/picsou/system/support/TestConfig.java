package com.picsou.system.support;

import java.nio.file.Path;

/**
 * Configuração da execução, lida de variáveis de ambiente (mesmas da suíte Playwright em
 * frontend/e2e-system, para as duas rodarem contra a mesma instância).
 *
 * <ul>
 *   <li>PICSOU_URL: endereço do FRONTEND, que repassa /api ao backend (padrão https://localhost:5173)</li>
 *   <li>E2E_USERNAME / E2E_PASSWORD: usuário existente na instância sob teste</li>
 *   <li>HEADLESS: "false" para ver o navegador durante o teste (padrão true)</li>
 * </ul>
 */
public final class TestConfig {

    private TestConfig() {
    }

    public static String baseUrl() {
        String url = System.getenv().getOrDefault("PICSOU_URL", "https://localhost:5173");
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public static String username() {
        return System.getenv("E2E_USERNAME");
    }

    public static String password() {
        return System.getenv("E2E_PASSWORD");
    }

    public static boolean hasCredentials() {
        return username() != null && !username().isBlank() && password() != null && !password().isBlank();
    }

    public static boolean headless() {
        return !"false".equalsIgnoreCase(System.getenv("HEADLESS"));
    }

    /** Planilhas de teste compartilhadas com a suíte Playwright. */
    public static Path fixture(String fileName) {
        return Path.of("..", "frontend", "e2e-system", "fixtures", fileName).toAbsolutePath().normalize();
    }

    /** Pasta onde os prints de cada passo são gravados (para a documentação da entrega). */
    public static Path screenshotDir() {
        return Path.of("target", "screenshots").toAbsolutePath();
    }
}
