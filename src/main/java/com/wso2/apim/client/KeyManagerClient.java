package com.wso2.apim.client;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.net.ssl.SSLContext;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.net.http.*;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyStore;
import javax.net.ssl.TrustManagerFactory;

import java.util.*;

public class KeyManagerClient {

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient http;

    public static void main(String[] args) throws Exception {

        String truststorePath = null;
        String truststorePassword = "wso2carbon";

        // Read args:  --truststore <path>  --trustpass <password>
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--truststore":
                    truststorePath = args[++i];
                    break;
                case "--trustpass":
                    truststorePassword = args[++i];
                    break;
            }
        }

        KeyManagerClient client = new KeyManagerClient();

        // Initialize SSL if truststore provided
        client.initHttpClient(truststorePath, truststorePassword);

        client.run("config.json");
    }

    /**
     * Initialize HttpClient with custom truststore
     */
    private void initHttpClient(String truststorePath, String truststorePassword) throws Exception {
        if (truststorePath == null) {
            // No truststore given → use default JVM trust
            this.http = HttpClient.newBuilder().build();
            return;
        }

        if (!Files.exists(Paths.get(truststorePath))) {
            throw new FileNotFoundException("Truststore not found: " + truststorePath);
        }

        System.out.println("Using truststore: " + truststorePath);

        KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
        try (InputStream in = Files.newInputStream(Paths.get(truststorePath))) {
            trustStore.load(in, truststorePassword.toCharArray());
        }

        TrustManagerFactory tmf =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, tmf.getTrustManagers(), null);

        this.http = HttpClient.newBuilder()
                .sslContext(sslContext)
                .build();
    }

    public void run(String configPath) throws Exception {

        // Load config.json
        InputStream is = KeyManagerClient.class.getClassLoader().getResourceAsStream("config.json");
        if (is == null) {
            throw new FileNotFoundException("config.json not found in resources!");
        }

        Config config = mapper.readValue(is, Config.class);

        // If KM same for all tenants → use first one
        Map<String, Object> sharedKM = null;
        if (config.isAllKMSame) {
            sharedKM = config.data.get(0).kmDetails;
        }

        // Loop through tenants
        for (TenantData tenant : config.data) {

            String tenantKMJson = mapper.writeValueAsString(
                    config.isAllKMSame ? sharedKM : tenant.kmDetails
            );

            System.out.println("\n=== Processing tenant: " + tenant.userName + " ===");

            // Step 1 — Generate access token
            String token = getAccessToken(
                    config.clientID,
                    config.clientSecret,
                    tenant.userName,
                    tenant.password,
                    config.tokenURL
            );

            if (token == null) {
                System.out.println("Failed to get token for " + tenant.userName);
                continue;
            }

            // Step 2 — Create KM
            sendKMCreateRequest(token, tenantKMJson, config.kmURL);
        }
    }

    private String getAccessToken(
            String clientID, String clientSecret,
            String username, String password,
            String tokenURL
    ) throws Exception {

        String basicAuth = Base64.getEncoder()
                .encodeToString((clientID + ":" + clientSecret).getBytes());

        String body = "grant_type=password&username=" + username +
                "&password=" + password +
                "&scope=apim:admin apim:tier_view";

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(tokenURL))
                .header("Authorization", "Basic " + basicAuth)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());

        if (res.statusCode() != 200) {
            System.out.println("Token Error: " + res.body());
            return null;
        }

        return mapper.readTree(res.body()).get("access_token").asText();
    }

    private void sendKMCreateRequest(String token, String json, String kmUrl) throws Exception {

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(kmUrl))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());

        if (res.statusCode() == 201) {
            System.out.println("KM Created Successfully");
        } else if (res.statusCode() == 409) {
            System.out.println("⚠️ KM Already Exists (409)");
        } else if (res.statusCode() == 400) {
            System.out.println("Validation Error: " + res.body());
        } else {
            System.out.println("Unexpected Error " + res.statusCode() + ": " + res.body());
        }
    }
}
