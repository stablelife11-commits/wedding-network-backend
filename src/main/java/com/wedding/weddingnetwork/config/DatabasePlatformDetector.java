package com.wedding.weddingnetwork.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;

@Component
@RequiredArgsConstructor
@Slf4j
public class DatabasePlatformDetector {

    private final DataSource dataSource;

    @Getter
    private boolean mySql = true;

    @PostConstruct
    public void detect() {
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            String product = meta.getDatabaseProductName();
            this.mySql = product != null && product.toLowerCase().contains("mysql");
            log.info("Detected database platform: {} (isMySql={})", product, this.mySql);
        } catch (Exception e) {
            log.warn("Could not detect database platform, defaulting to MySQL mode: {}", e.getMessage());
            this.mySql = true;
        }
    }
}

