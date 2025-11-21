package com.wso2.apim.client;

import java.util.List;
import java.util.Map;

public class Config {
    public String clientID;
    public String clientSecret;
    public String tokenURL;
    public String kmURL;
    public String baseKMURL;
    public Map<String, Object> kmConfig;

    public List<TenantData> data;

    // Helper class to map nested paths in the KM config
    public static class KMConfigPaths {
        public String introspectionEndpoint;
        public String clientRegistrationEndpoint;
        public String tokenEndpoint;
        public String revokeEndpoint;
        public String userInfoEndpoint;
        public String authorizeEndpoint;
        public String scopeManagementEndpoint;
    }
}