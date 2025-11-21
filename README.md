# WSO2KeyManagerClient
This tool simplifies the process of creating the same Key Manager (KM) configuration across multiple tenants in a WSO2 API Manager setup. It uses a centralized configuration template (`config.json`) and dynamically adjusts the endpoints and credentials for each tenant.

## 1. Prerequisites

Before running the tool, make sure you have the following:

* **Java Development Kit (JDK) 11 or newer** installed.
* The tool is compiled into an executable JAR file (e.g., `WSO2APIMMultiTenantTool.jar`, usually found in the `target/` directory).
* **WSO2 API Manager (APIM)** and the **Key Manager (KM)** (WSO2 Identity Server) are running.
* A Service provider credentials to access APIM via Admin API. How to create a service provider [1]

Example CURL command to create a service provider

```declarative
curl --location 'https://localhost:9443/client-registration/v0.17/register' \
--header 'Authorization: Basic <BASE64(username:password)>' \
--header 'Content-Type: application/json' \
--data ' {
  "callbackUrl":"www.example.com",
  "clientName":"rest_api_admin",
  "owner":"admin",
  "grantType":"client_credentials password refresh_token",
  "saasApp":true
  }'
```

---

## 2. Running the Tool (Execution)

The tool is run from your command line / IDE using Java.

### Command Structure

The tool requires two optional command-line arguments to handle **SSL/TLS connections**, which is typically necessary when your WSO2 instances use **self-signed certificates** in development or testing environments.

| Argument | Description                                                                                                                       | 
| :--- |:----------------------------------------------------------------------------------------------------------------------------------| 
| `--truststore <path>` | Specifies the **absolute path** to your WSO2 client truststore file. This is crucial for trusting the Key Manager's certificates. |
| `--trustpass <password>`| Specifies the password for the truststore file. The default for WSO2 is `wso2carbon`.                                             |

### Build the JAR file 

mvn clean install

###  Run

Use the following command format, replacing the generic paths with the specific paths on your machine:

```bash
java -jar path/to/your/keymanager-setup-tool-1.0.0-SNAPSHOT-jar-with-dependencies.jar  \
--truststore /Users/username/Workspace/.../wso2am-4.5.0/repository/resources/security/client-truststore.jks \
--trustpass wso2carbon
```

Successful run will show similar output on console.

```declarative
=== Processing tenant: admin@test1.com (test1.com) ===
KM Created Successfully

=== Processing tenant: admin (carbon.super) ===
KM Created Successfully

```

## 3. Configuration file structure

`src/main/resources/config.json` file contains the configurations that will be used to set keymanagers

#### Sample Structure

```declarative
{
  "clientID": "v8pw_Nu_ZY5kChU_sZYky3qIC123", // Client credentials for access admin API
  "clientSecret": "VFcfRRngEMzkF7UjVlIU8TvW5XYZ",
  "tokenURL": "https://localhost:9443/oauth2/token", // Token endpoint for WSO2 APIM - Use current resident key manager of APIM
  "kmURL": "https://localhost:9443/api/am/admin/v4/key-managers", // The API endpoint to add a new key manager [2]
  "baseKMURL": "https://localhost:9444", // The base URL for the WSO2 IS 7.1 - This will be used in all the tenants
  "kmConfig": {
    "name": "WSO2IS",  // Key Manager name - For tenants this will add _FOR_TENANT_DOMAIN eg WSO2IS_FOR_TEST1_COM
    "displayName": "WSO2IS", // Same as name
    "type": "WSO2-IS-7", // Type of the KM - Keep this WSO2-IS-7
    "description": "This is a new KM",
    "endpoints": [],
    "certificates": { // Certificate details - Keep JWKS if you prefer - If PEM is used modify accordingly
      "type": "JWKS",
      "value_path": "/oauth2/jwks"
    },
    "issuer_path": "/oauth2/token", // UI: Issuer
    "alias": "",
    "availableGrantTypes": [ // Default grant types used in UI
      "refresh_token",
      "urn:ietf:params:oauth:grant-type:saml2-bearer",
      "password",
      "client_credentials",
      "iwa:ntlm",
      "urn:ietf:params:oauth:grant-type:device_code",
      "authorization_code",
      "account_switch",
      "urn:ietf:params:oauth:grant-type:token-exchange",
      "organization_switch",
      "urn:ietf:params:oauth:grant-type:jwt-bearer"
    ],
    "enableTokenGeneration": true,
    "enableTokenEncryption": false,
    "enableTokenHashing": false,
    "enableMapOAuthConsumerApps": true,
    "enableOAuthAppCreation": true,
    "enableSelfValidationJWT": true,
    "claimMapping": [],
    "consumerKeyClaim": "azp",
    "scopesClaim": "scope",
    "tokenValidation": [],
    "enabled": true,
    "additionalProperties": {
      "Username": "admin",
      "Password": "admin",
      "api_resource_management_endpoint_path": "/api/server/v1/api-resources",
      "is7_roles_endpoint_path": "/scim2/v2/Roles",
      "enable_roles_creation": true
    },
    "permissions": null,
    "tokenType": "DIRECT",
    "allowedOrganizations": ["ALL"],
    "paths": {  // For URLs, code will automatically add WSO2 IS base URL and tenant section eg : https://localhost:9444/t/test1.com/api/identity/oauth2/dcr/v1.1/register
      "introspectionEndpoint": "/oauth2/introspect",
      "clientRegistrationEndpoint": "/api/identity/oauth2/dcr/v1.1/register",
      "tokenEndpoint": "/oauth2/token",
      "revokeEndpoint": "/oauth2/revoke",
      "userInfoEndpoint": "/scim2/Me",
      "authorizeEndpoint": "/oauth2/authorize",
      "scopeManagementEndpoint": "/api/identity/oauth2/v1.0/scopes"
    }
  },
  "data": [ // Per-tenant confugrations - Each object in this list refers to a tenant in the system
    {
      "userName": "admin@test1.com", // Admin user name of the tenant (test1.com)
      "password": "admin123", // Admin user password of the tenant.
      "tenantDomain": "test1.com", // Tenant domain - This will be added to the URL
      "kmUsername": "admin@test1.com", // Correstponding tenant admin user name in WSO2 IS side. This will be used to fill admin user name and password when creating a KM in APIM side
      "kmPassword": "admin123"
    },
    {
      "userName": "admin",
      "password": "admin123",
      "tenantDomain": "carbon.super",
      "kmUsername": "admin",
      "kmPassword": "admin123"
    }
  ]
}

```

## 4. Clean up

Once key managers are added. Please delete service provider created for invoking admin API using super tenant's carbon console.

![img.png](img.png)

## 5. References 

[1] https://apim.docs.wso2.com/en/4.5.0/reference/product-apis/admin-apis/admin-v4/admin-v4/#section/Authentication

[2] https://apim.docs.wso2.com/en/4.5.0/reference/product-apis/admin-apis/admin-v4/admin-v4/#tag/Key-Manager-(Collection)/paths/~1key-managers/get