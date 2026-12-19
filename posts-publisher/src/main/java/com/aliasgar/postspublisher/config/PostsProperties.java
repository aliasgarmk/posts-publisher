package com.aliasgar.postspublisher.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "posts")
public class PostsProperties {

    private String contentDir;
    private String trackerFile;

    public String getContentDir()  { return contentDir; }
    public String getTrackerFile() { return trackerFile; }

    public void setContentDir(String contentDir)   { this.contentDir = contentDir; }
    public void setTrackerFile(String trackerFile) { this.trackerFile = trackerFile; }
}
