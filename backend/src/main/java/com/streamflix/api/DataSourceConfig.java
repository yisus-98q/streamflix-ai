package com.streamflix.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;

/**
 * Usa PostgreSQL si responde; si no, arranca con H2 en memoria (modo PostgreSQL) para que la demo
 * funcione sin Docker. El motor activo se informa en /api/stats.
 */
@Configuration
public class DataSourceConfig {
    private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);
    public static volatile String active = "?";

    @Bean
    public DataSource dataSource(@Value("${streamflix.db.url}") String url,
                                 @Value("${streamflix.db.user}") String user,
                                 @Value("${streamflix.db.password}") String password) {
        try {
            DriverManager.setLoginTimeout(3);
            try (Connection c = DriverManager.getConnection(url, user, password)) {
                active = "PostgreSQL " + c.getMetaData().getDatabaseProductVersion();
            }
            log.info("Base de datos: {}", active);
            return DataSourceBuilder.create().url(url).username(user).password(password).build();
        } catch (Exception e) {
            active = "H2 en memoria (respaldo: PostgreSQL no disponible)";
            log.warn("PostgreSQL no disponible en {} ({}). Usando H2 en memoria.", url, e.getMessage());
            return DataSourceBuilder.create()
                    .url("jdbc:h2:mem:streamflix;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
                    .username("sa").password("").build();
        }
    }
}
