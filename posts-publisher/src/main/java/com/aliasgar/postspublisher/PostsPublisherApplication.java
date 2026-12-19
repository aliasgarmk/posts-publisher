package com.aliasgar.postspublisher;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan("com.aliasgar.postspublisher.config")
@EnableScheduling
public class PostsPublisherApplication {

    public static void main(String[] args) {
        SpringApplication.run(PostsPublisherApplication.class, args);
    }
}
