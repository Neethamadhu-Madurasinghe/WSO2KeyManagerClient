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

        // Loop through tenants
        for (TenantData tenant : config.data) {

            String tenantKMJson = generateTenantKMJson(config, tenant);

            System.out.println("\n=== Processing tenant: " + tenant.userName + " (" + tenant.tenantDomain + ") ===");
            // System.out.println("KM JSON: " + tenantKMJson); // Uncomment to debug generated JSON

            // Step 1 — Generate access token (uses tenant.userName and tenant.password for APIM access)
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

    /**
     * Constructs the final KM JSON for a specific tenant by applying tenant domain
     * and specific KM credentials to the base KM configuration paths.
     */
    @SuppressWarnings("unchecked")
    private String generateTenantKMJson(Config config, TenantData tenant) throws Exception {
        Map<String, Object> kmConfig = new HashMap<>(config.kmConfig);
        String tenantDomain = tenant.tenantDomain;
        String baseKMURL = config.baseKMURL;

        // 1. Build the tenant-aware URL prefix and name suffix
        String tenantPrefix = "";
        String baseKMNameSuffix = "";

        if (!"carbon.super".equals(tenantDomain)) {
            tenantPrefix = "/t/" + tenantDomain;
            baseKMNameSuffix = "_FOR_" + tenantDomain.toUpperCase().replace('.', '_');
        }

        // 2. Set tenant-specific name
        kmConfig.put("name", kmConfig.get("name") + baseKMNameSuffix);
        kmConfig.put("displayName", kmConfig.get("displayName") + baseKMNameSuffix);

        // 3. Construct all endpoint URLs
        Map<String, String> paths = (Map<String, String>) kmConfig.get("paths");
        kmConfig.remove("paths");

        for (Map.Entry<String, String> entry : paths.entrySet()) {
            String fullPath = baseKMURL + tenantPrefix + entry.getValue();
            kmConfig.put(entry.getKey(), fullPath);

            // Set 'display' versions for token/revoke endpoints
            if (entry.getKey().equals("tokenEndpoint")) {
                kmConfig.put("displayTokenEndpoint", fullPath);
            } else if (entry.getKey().equals("revokeEndpoint")) {
                kmConfig.put("displayRevokeEndpoint", fullPath);
            }
        }

        // 4. Handle paths for certificates/jwks_uri and issuer
        Map<String, Object> certificates = (Map<String, Object>) kmConfig.get("certificates");
        if (certificates != null && certificates.containsKey("value_path")) {
            String certPath = (String) certificates.remove("value_path");
            certificates.put("value", baseKMURL + tenantPrefix + certPath);
        }

        if (kmConfig.containsKey("issuer_path")) {
            String issuerPath = (String) kmConfig.remove("issuer_path");
            kmConfig.put("issuer", baseKMURL + tenantPrefix + issuerPath);
        }

        // 5. Handle paths in additionalProperties and inject KM specific credentials
        Map<String, Object> additionalProperties = (Map<String, Object>) kmConfig.get("additionalProperties");
        if (additionalProperties != null) {
            String apiResourcePath = (String) additionalProperties.remove("api_resource_management_endpoint_path");
            if (apiResourcePath != null) {
                additionalProperties.put("api_resource_management_endpoint", baseKMURL + tenantPrefix + apiResourcePath);
            }

            String rolesPath = (String) additionalProperties.remove("is7_roles_endpoint_path");
            if (rolesPath != null) {
                additionalProperties.put("is7_roles_endpoint", baseKMURL + tenantPrefix + rolesPath);
            }

            // Inject KM specific Username/Password (as requested)
            additionalProperties.put("Username", tenant.kmUsername);
            additionalProperties.put("Password", tenant.kmPassword);
        }

        return mapper.writeValueAsString(kmConfig);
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
            System.out.println("KM Already Exists (409)");
        } else if (res.statusCode() == 400) {
            System.out.println("Validation Error: " + res.body());
        } else {
            System.out.println("Unexpected Error " + res.statusCode() + ": " + res.body());
        }
    }
}