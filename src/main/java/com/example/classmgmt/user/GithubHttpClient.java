package com.example.classmgmt.user;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.*;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class GithubHttpClient implements GithubClient {
    private static final String LOGIN = "https://github.com/login/";
    private static final String TOKEN = "oauth/access_token";
    private final String clientId;
    private final String secret;
    private final String redirect;
    private final RestClient http;

    public GithubHttpClient(@Value("${GITHUB_CLIENT_ID:}") String clientId,
                            @Value("${GITHUB_CLIENT_SECRET:}") String secret,
                            @Value("${GITHUB_REDIRECT_URI:}") String redirect) {
        this.clientId = clientId;
        this.secret = secret;
        this.redirect = redirect.isBlank() ? "http://localhost:8080/api/auth/github/callback" : redirect;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        http = RestClient.builder().requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "class-management")
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE).build();
    }

    public boolean available() {
        return clientId != null && !clientId.isBlank() && secret != null && !secret.isBlank()
                && (redirect.startsWith("https://") || redirect.startsWith("http://localhost:"));
    }

    private JsonNode post(String path, String... params) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", clientId);
        for (int i = 0; i < params.length; i += 2) form.add(params[i], params[i + 1]);
        var body = http.post().uri(LOGIN + path).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(JsonNode.class);
        if (body == null) throw invalid();
        return body;
    }

    private RestClientException invalid() {
        return new RestClientException("GitHub 授权响应无效");
    }

    public Device start() {
        var json = post("device/code");
        var device = new Device(json.path("device_code").asText(""), json.path("user_code").asText(""),
                json.path("verification_uri").asText(""), json.path("expires_in").asInt(),
                json.path("interval").asInt(5));
        if (device.deviceCode().isBlank() || device.userCode().isBlank() || device.expiresIn() <= 0
                || device.interval() < 1 || !"https://github.com/login/device".equals(device.verificationUri()))
            throw invalid();
        return device;
    }

    public Result poll(String deviceCode) {
        var json = post(TOKEN, "device_code", deviceCode, "grant_type", "urn:ietf:params:oauth:grant-type:device_code");
        if (json.hasNonNull("error")) return new Result(json.path("error").asText(), null);
        return new Result(null, identity(json));
    }

    public URI authorize(String state, String challenge) {
        return UriComponentsBuilder.fromUriString(LOGIN + "oauth/authorize")
                .queryParam("client_id", clientId).queryParam("redirect_uri", redirect)
                .queryParam("state", state).queryParam("code_challenge", challenge)
                .queryParam("code_challenge_method", "S256").build().encode().toUri();
    }

    public Identity callback(String code, String verifier) {
        return identity(post(TOKEN, "client_secret", secret, "code", code,
                "redirect_uri", redirect, "code_verifier", verifier));
    }

    private Identity identity(JsonNode json) {
        var access = json.path("access_token").asText("");
        if (access.isBlank()) throw invalid();
        var user = http.get().uri("https://api.github.com/user")
                .headers(headers -> headers.setBearerAuth(access)).retrieve().body(JsonNode.class);
        if (user == null || !user.path("id").isIntegralNumber() || !user.path("id").canConvertToLong()
                || user.path("id").asLong() <= 0 || user.path("login").asText("").isBlank()) throw invalid();
        return new Identity(user.path("id").asLong(), user.path("login").asText());
    }
}
