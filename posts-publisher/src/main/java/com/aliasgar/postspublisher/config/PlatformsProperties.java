package com.aliasgar.postspublisher.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "platforms")
public class PlatformsProperties {

    private LinkedIn linkedin = new LinkedIn();

    public LinkedIn getLinkedin() { return linkedin; }

    public void setLinkedin(LinkedIn linkedin) { this.linkedin = linkedin; }

    public static class LinkedIn {
        private String accessToken = "";
        private String authorUrn   = "";
        private String topmateUrl  = "";
        private String gumroadUrl  = "";
        private String version     = "202506";

        public String getAccessToken() { return accessToken; }
        public String getAuthorUrn()   { return authorUrn; }
        public String getTopmateUrl()  { return topmateUrl; }
        public String getGumroadUrl()  { return gumroadUrl; }
        public String getVersion()     { return version; }
        public void setAccessToken(String v) { this.accessToken = v; }
        public void setAuthorUrn(String v)   { this.authorUrn = v; }
        public void setTopmateUrl(String v)  { this.topmateUrl = v; }
        public void setGumroadUrl(String v)  { this.gumroadUrl = v; }
        public void setVersion(String v)     { this.version = v; }
    }

}
