package com.picsou.e2e.support;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fixture idempotente via API REST do Picsou Finance para preparar as pré-condições
 * antes do teste E2E:
 * 1) conclui o wizard inicial (/api/setup/admin + /api/setup/complete) se a instância estiver zerada;
 * 2) autentica como administradora e garante ao menos 1 conta bancária (exigida ao criar metas);
 * 3) garante a existência de um segundo membro familiar com login ativado;
 * 4) redefine o compartilhamento de metas da administradora para NONE antes de cada teste,
 *    assegurando que a ativação para ALL seja exercitada genuinamente pela interface web.
 */
public class PicsouApiFixture {

    private final String baseUrl;
    private final HttpClient http;
    private String cookieHeader;

    public PicsouApiFixture(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    }

    public void prepararCenarioFamiliar(
        String adminUser,
        String adminPass,
        String adminDisplayName,
        String memberDisplayName,
        String memberPass
    ) {
        try {
            garantirSetupCompleto(adminUser, adminPass, adminDisplayName);
            autenticarAdmin(adminUser, adminPass);
            garantirContaAdmin();
            garantirSegundoMembroAtivado(memberDisplayName, memberPass);
            redefinirCompartilhamentoMetasParaNone();
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Falha ao preparar pré-condições E2E via API", e);
        }
    }

    private void garantirSetupCompleto(String adminUser, String adminPass, String displayName)
        throws IOException, InterruptedException {
        HttpResponse<String> status = send("GET", "/api/setup/status", null);
        if (status.body().contains("\"COMPLETE\"")) {
            return;
        }
        String adminPayload = """
            {"username":"%s","password":"%s","displayName":"%s","avatarColor":"#6366f1"}
            """.formatted(adminUser, adminPass, displayName);
        HttpResponse<String> rAdmin = send("POST", "/api/setup/admin", adminPayload);
        if (rAdmin.statusCode() >= 400 && rAdmin.statusCode() != 409) {
            throw new IllegalStateException("Erro ao criar admin no setup: " + rAdmin.statusCode() + " " + rAdmin.body());
        }
        HttpResponse<String> rComplete = send("POST", "/api/setup/complete", "{}");
        if (rComplete.statusCode() >= 400 && rComplete.statusCode() != 409) {
            throw new IllegalStateException("Erro ao completar setup: " + rComplete.statusCode() + " " + rComplete.body());
        }
    }

    private void autenticarAdmin(String username, String password) throws IOException, InterruptedException {
        String payload = """
            {"username":"%s","password":"%s","rememberMe":false}
            """.formatted(username, password);
        HttpResponse<String> resp = send("POST", "/api/auth/login", payload);
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("Login admin na fixture falhou: " + resp.statusCode() + " " + resp.body());
        }
        // Extrai cookies manualmente pois em localhost HTTP o CookieManager ignora a flag Secure
        this.cookieHeader = resp.headers().allValues("set-cookie").stream()
            .map(h -> h.split(";", 2)[0].trim())
            .reduce((a, b) -> a + "; " + b)
            .orElse("");
    }

    private void garantirContaAdmin() throws IOException, InterruptedException {
        HttpResponse<String> list = send("GET", "/api/accounts", null);
        if (list.statusCode() == 200 && list.body().contains("\"id\"")) {
            return;
        }
        String payload = """
            {"name":"Conta Corrente Familiar","type":"CHECKING","provider":"Picsou Bank","currency":"EUR","currentBalance":5000,"isManual":true,"color":"#10b981"}
            """;
        HttpResponse<String> created = send("POST", "/api/accounts", payload);
        if (created.statusCode() >= 400) {
            throw new IllegalStateException("Erro ao criar conta na fixture: " + created.statusCode() + " " + created.body());
        }
    }

    private void garantirSegundoMembroAtivado(String displayName, String password)
        throws IOException, InterruptedException {
        HttpResponse<String> membersResp = send("GET", "/api/family/members", null);
        String body = membersResp.body();

        Long memberId = extrairIdDoMembroPorNome(body, displayName);
        boolean jaAtivado = memberId != null && membroJaEstaAtivado(body, displayName);
        if (jaAtivado) {
            return;
        }

        if (memberId == null) {
            String createPayload = """
                {"displayName":"%s","avatarColor":"#ec4899"}
                """.formatted(displayName);
            HttpResponse<String> created = send("POST", "/api/family/members", createPayload);
            if (created.statusCode() >= 400) {
                throw new IllegalStateException("Erro ao criar membro na fixture: " + created.statusCode() + " " + created.body());
            }
            memberId = extrairPrimeiroLong(created.body(), "\"id\"\\s*:\\s*(\\d+)");
        }

        HttpResponse<String> actLink = send("POST", "/api/family/members/" + memberId + "/activate", "{}");
        if (actLink.statusCode() >= 400) {
            throw new IllegalStateException("Erro ao gerar link de ativação: " + actLink.statusCode() + " " + actLink.body());
        }
        String token = extrairGrupo(actLink.body(), "/activate/([a-fA-F0-9]+)");

        String activatePayload = """
            {"password":"%s","acknowledgedWarning":true}
            """.formatted(password);
        HttpResponse<String> activated = send("POST", "/api/auth/activate/" + token, activatePayload);
        if (activated.statusCode() >= 400) {
            throw new IllegalStateException("Erro ao ativar membro: " + activated.statusCode() + " " + activated.body());
        }
    }

    private void redefinirCompartilhamentoMetasParaNone() throws IOException, InterruptedException {
        String payload = """
            {"resourceType":"GOAL","sharingLevel":"NONE"}
            """;
        HttpResponse<String> resp = send("PUT", "/api/family/sharing", payload);
        if (resp.statusCode() >= 400) {
            throw new IllegalStateException("Erro ao resetar sharing GOAL: " + resp.statusCode() + " " + resp.body());
        }
    }

    private HttpResponse<String> send(String method, String path, String jsonBody)
        throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + path))
            .timeout(Duration.ofSeconds(15))
            .header("Accept", "application/json");
        if (cookieHeader != null && !cookieHeader.isBlank()) {
            builder.header("Cookie", cookieHeader);
        }
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Long extrairIdDoMembroPorNome(String json, String displayName) {
        Pattern p = Pattern.compile("\\{[^{}]*\"id\"\\s*:\\s*(\\d+)[^{}]*\"displayName\"\\s*:\\s*\"" + Pattern.quote(displayName) + "\"[^{}]*\\}");
        Matcher m = p.matcher(json);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        Pattern pRev = Pattern.compile("\\{[^{}]*\"displayName\"\\s*:\\s*\"" + Pattern.quote(displayName) + "\"[^{}]*\"id\"\\s*:\\s*(\\d+)[^{}]*\\}");
        Matcher mRev = pRev.matcher(json);
        return mRev.find() ? Long.parseLong(mRev.group(1)) : null;
    }

    private static boolean membroJaEstaAtivado(String json, String displayName) {
        Pattern p = Pattern.compile("\\{[^{}]*\"displayName\"\\s*:\\s*\"" + Pattern.quote(displayName) + "\"[^{}]*\\}");
        Matcher m = p.matcher(json);
        return m.find() && m.group().contains("\"activated\":true");
    }

    private static Long extrairPrimeiroLong(String text, String regex) {
        return Long.parseLong(extrairGrupo(text, regex));
    }

    private static String extrairGrupo(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        if (!m.find()) {
            throw new IllegalStateException("Padrão não encontrado (" + regex + ") em: " + text);
        }
        return m.group(1);
    }
}
