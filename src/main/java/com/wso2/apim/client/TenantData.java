package com.wso2.apim.client;

import java.util.Map;

public class TenantData {
    public String userName;
    public String password;
    public String tenantDomain;

    // NEW FIELDS for KM communication credentials
    public String kmUsername;
    public String kmPassword;

    public Map<String, Object> kmDetails;
}