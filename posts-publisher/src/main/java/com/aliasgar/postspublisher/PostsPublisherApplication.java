package com.aliasgar.postspublisher;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan("com.aliasgar.postspublisher.config")
public class PostsPublisherApplication {

    public static void main(String[] args) {
        SpringApplication.run(PostsPublisherApplication.class, args);
    }
}
