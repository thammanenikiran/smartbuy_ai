package com.smartbuy.config;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * Exposes live MySQL database connectivity as Micrometer gauge {@code smartbuy.db.connectivity.up}
 * (1.0 = reachable, 0.0 = connectivity failure) without leaking database credentials or SQL details.
 */
@Component
public class DbConnectivityMetrics implements MeterBinder {

    private static final Logger log = LoggerFactory.getLogger(DbConnectivityMetrics.class);

    private final ObjectProvider<DataSource> dataSourceProvider;

    public DbConnectivityMetrics(ObjectProvider<DataSource> dataSourceProvider) {
        this.dataSourceProvider = dataSourceProvider;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        if (dataSourceProvider.getIfAvailable() == null) {
            return;
        }
        Gauge.builder("smartbuy.db.connectivity.up", this, DbConnectivityMetrics::checkConnectivity)
                .description("Database connectivity status (1 = connected, 0 = unreachable)")
                .register(registry);
    }

    private double checkConnectivity() {
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource == null) {
            return 0.0;
        }
        try (Connection conn = dataSource.getConnection()) {
            return conn.isValid(2) ? 1.0 : 0.0;
        } catch (Exception ex) {
            log.warn("Database connectivity probe failed: {}", ex.getClass().getSimpleName());
            return 0.0;
        }
    }
}
