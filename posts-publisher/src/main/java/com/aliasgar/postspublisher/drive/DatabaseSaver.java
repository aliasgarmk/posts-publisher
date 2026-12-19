package com.aliasgar.postspublisher.drive;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.sql.DataSource;
import java.io.IOException;

/**
 * Saves the in-memory database to the Google Drive folder after every request that may have changed it. The
 * timer retries failed saves and picks up changes made outside a request.
 */
@Component
public class DatabaseSaver extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSaver.class);

    private final DatabaseSnapshot snapshot;
    private final DataSource dataSource;
    private volatile String lastError;

    public DatabaseSaver(DatabaseSnapshot snapshot, DataSource dataSource) {
        this.snapshot = snapshot;
        this.dataSource = dataSource;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } finally {
            save();
        }
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    @PreDestroy
    public void save() {
        try {
            snapshot.saveIfChanged(dataSource);
            lastError = null;
        } catch (Exception e) {
            lastError = e.getMessage();
            log.error("Database NOT saved to the Google Drive folder: {}", e.getMessage());
        }
    }

    /** Null when everything is saved; shown as a banner otherwise. */
    public String getLastError() {
        return lastError;
    }
}
