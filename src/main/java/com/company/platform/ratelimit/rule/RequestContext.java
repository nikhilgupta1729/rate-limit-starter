package com.company.platform.ratelimit.rule;

/**
 * Context information for a request to determine which rate limit rule applies.
 * Populated from incoming HTTP request.
 */
public class RequestContext {
    
    private final String api;
    private final String method;
    private final String clientId;
    private final String userId;
    private final String ip;
    
    public RequestContext(String api, String method, String clientId, String userId, String ip) {
        this.api = api;
        this.method = method;
        this.clientId = clientId;
        this.userId = userId;
        this.ip = ip;
    }
    
    public String getApi() {
        return api;
    }
    
    public String getMethod() {
        return method;
    }
    
    public String getClientId() {
        return clientId;
    }
    
    public String getUserId() {
        return userId;
    }
    
    public String getIp() {
        return ip;
    }
    
    @Override
    public String toString() {
        return "RequestContext{" +
                "api='" + api + '\'' +
                ", method='" + method + '\'' +
                ", clientId='" + clientId + '\'' +
                ", userId='" + userId + '\'' +
                ", ip='" + ip + '\'' +
                '}';
    }
}
