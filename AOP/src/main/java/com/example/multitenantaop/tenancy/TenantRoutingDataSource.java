package com.example.multitenantaop.tenancy;

import javax.sql.DataSource;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

public class TenantRoutingDataSource extends AbstractRoutingDataSource {
    private volatile boolean ready;

    @Override
    protected Object determineCurrentLookupKey() {
        return TenantContext.get();
    }

    @Override
    protected DataSource determineTargetDataSource() {
        if (ready && TenantContext.get() == null) {
            throw new IllegalStateException("Tenant routing context is required");
        }
        return super.determineTargetDataSource();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void requireTenantAfterStartup() {
        ready = true;
    }
}
