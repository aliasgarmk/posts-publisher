package com.aliasgar.postspublisher.drive;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

@Configuration
public class DatabaseConfig {

    /** Filled from Drive before anything else, Hibernate's schema update included, can use it. */
    @Bean
    public DataSource dataSource(DataSourceProperties properties, DatabaseSnapshot snapshot) {
        HikariDataSource dataSource = properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
        snapshot.restoreInto(dataSource);
        return dataSource;
    }
}
