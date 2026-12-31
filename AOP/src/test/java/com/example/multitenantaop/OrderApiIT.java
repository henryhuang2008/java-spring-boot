package com.example.multitenantaop;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.List;
import javax.sql.DataSource;
import com.example.multitenantaop.audit.AuditEventRepository;
import com.example.multitenantaop.order.ReservationResult;
import com.example.multitenantaop.tenancy.TenantContext;
import com.example.multitenantaop.tenancy.TenantSelection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RedissonClient;
import org.redisson.api.RLock;
import org.redisson.Redisson;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@Import(OrderApiIT.ObservationConfig.class)
class OrderApiIT {
    @Container
    static final PostgreSQLContainer tenantA = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("aop_tenant_a");

    @Container
    static final PostgreSQLContainer tenantB = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("aop_tenant_b");

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.tenants.databases.tenant-a.jdbc-url", tenantA::getJdbcUrl);
        registry.add("app.tenants.databases.tenant-a.username", tenantA::getUsername);
        registry.add("app.tenants.databases.tenant-a.password", tenantA::getPassword);
        registry.add("app.tenants.databases.tenant-b.jdbc-url", tenantB::getJdbcUrl);
        registry.add("app.tenants.databases.tenant-b.username", tenantB::getUsername);
        registry.add("app.tenants.databases.tenant-b.password", tenantB::getPassword);
        registry.add("DB_PASSWORD", tenantA::getPassword);
        registry.add("DEMO_A_PASSWORD_HASH", () -> "{bcrypt}" + new BCryptPasswordEncoder().encode("alice-test"));
        registry.add("DEMO_B_PASSWORD_HASH", () -> "{bcrypt}" + new BCryptPasswordEncoder().encode("bob-test"));
        registry.add("app.redis.host", redis::getHost);
        registry.add("app.redis.port", () -> redis.getMappedPort(6379));
        registry.add("app.lock.wait-time", () -> "150ms");
        registry.add("app.redis.command-timeout", () -> "1s");
        registry.add("app.redis.retry-attempts", () -> 0);
    }

    @Autowired MockMvc mvc;
    @Autowired @Qualifier("dataSource") DataSource routingDataSource;
    @Autowired ObservationAspect observation;
    @Autowired LockProbeAspect lockProbe;

    @BeforeEach
    void resetTenantData() throws Exception {
        observation.failAfterAudit.set(false);
        observation.completedWithLock.set(false);
        observation.loseLockAfterAudit.set(false);
        observation.lostLock = new CountDownLatch(1);
        observation.allowCommit = new CountDownLatch(1);
        lockProbe.watchSecond.set(false);
        lockProbe.secondAcquired = new CountDownLatch(1);
        for (PostgreSQLContainer tenant : new PostgreSQLContainer[] { tenantA, tenantB }) {
            try (var connection = DriverManager.getConnection(tenant.getJdbcUrl(), tenant.getUsername(), tenant.getPassword());
                 var statement = connection.createStatement()) {
                statement.execute("TRUNCATE audit_event, orders RESTART IDENTITY CASCADE");
                statement.execute("UPDATE inventory SET available = 10 WHERE product_id = 1");
            }
        }
    }

    @Test
    void tenantSelectionAndIsolation() throws Exception {
        mvc.perform(get("/api/inventory/1"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("alice", "alice-test")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-b"))
                .andExpect(status().isForbidden());

        createOrder("alice", "alice-test", "tenant-a", 2);
        createOrder("bob", "bob-test", "tenant-b", 3);
        mvc.perform(get("/api/orders/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(2));
        mvc.perform(get("/api/orders/999").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/1").header("Authorization", basic("bob", "bob-test"))
                .header("X-Tenant-Id", "tenant-b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(3));
        assertNull(TenantContext.get());
        assertNull(TenantSelection.get());
        assertThrows(IllegalStateException.class, () -> routingDataSource.getConnection());
    }

    @Test
    void reservationIsIdempotentAndTenantScoped() throws Exception {
        createOrder("alice", "alice-test", "tenant-a", 2);
        createOrder("bob", "bob-test", "tenant-b", 3);
        reserve("alice", "alice-test", "tenant-a", 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"));
        reserve("alice", "alice-test", "tenant-a", 1).andExpect(status().isOk());
        mvc.perform(get("/api/orders/1/audit").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("ORDER_RESERVED"))
                .andExpect(jsonPath("$[0].actorId").value("alice"));
        assertTrue(observation.completedWithLock.get());
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(8));
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("bob", "bob-test"))
                .header("X-Tenant-Id", "tenant-b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(10));
        mvc.perform(get("/api/orders/1/audit").header("Authorization", basic("bob", "bob-test"))
                .header("X-Tenant-Id", "tenant-b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void invalidOrderAndInsufficientStockDoNotChangeInventory() throws Exception {
        mvc.perform(post("/api/orders").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a").contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":1,\"quantity\":0}"))
                .andExpect(status().isBadRequest());
        createOrder("alice", "alice-test", "tenant-a", 11);
        reserve("alice", "alice-test", "tenant-a", 1).andExpect(status().isConflict());
        mvc.perform(get("/api/orders/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(10));
        mvc.perform(get("/api/orders/1/audit").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void auditFailureRollsBackReservation() throws Exception {
        createOrder("alice", "alice-test", "tenant-a", 2);
        observation.failAfterAudit.set(true);
        assertThrows(Exception.class, () -> reserve("alice", "alice-test", "tenant-a", 1));
        mvc.perform(get("/api/orders/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(10));
        mvc.perform(get("/api/orders/1/audit").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        assertTrue(observation.completedWithLock.get());
    }

    @Test
    void anotherThreadHoldingOrderLockReturnsConflict() throws Exception {
        createOrder("alice", "alice-test", "tenant-a", 2);
        createOrder("bob", "bob-test", "tenant-b", 3);
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + redis.getHost() + ":" + redis.getMappedPort(6379));
        RedissonClient competingClient = Redisson.create(config);
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            RLock lock = competingClient.getLock("lock:v1:tenant-a:order:1");
            lock.lock();
            acquired.countDown();
            try {
                release.await();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                if (lock.isHeldByCurrentThread()) lock.unlock();
            }
        });
        holder.start();
        try {
            assertTrue(acquired.await(5, TimeUnit.SECONDS));
            reserve("alice", "alice-test", "tenant-a", 1).andExpect(status().isConflict());
            reserve("bob", "bob-test", "tenant-b", 1).andExpect(status().isOk());
        } finally {
            release.countDown();
            holder.join(5000);
            competingClient.shutdown();
        }
        mvc.perform(get("/api/orders/1/audit").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/orders/1/audit").header("Authorization", basic("bob", "bob-test"))
                .header("X-Tenant-Id", "tenant-b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void concurrentRequestsForSameOrderReserveOnce() throws Exception {
        createOrder("alice", "alice-test", "tenant-a", 2);
        List<Integer> results = raceReservations(1, 1);
        assertTrue(results.contains(200));
        assertTrue(results.stream().allMatch(code -> code == 200 || code == 409));
        expectAvailable(8);
        expectAuditCount(1, 1);
    }

    @Test
    void differentOrdersCompetingForLastUnitCannotOversell() throws Exception {
        setAvailable(1);
        createOrder("alice", "alice-test", "tenant-a", 1);
        createOrder("alice", "alice-test", "tenant-a", 1, 2);
        List<Integer> results = raceReservations(1, 2);
        assertEquals(1, results.stream().filter(code -> code == 200).count());
        assertEquals(1, results.stream().filter(code -> code == 409).count());
        expectAvailable(0);
        int auditCount = auditCount(1) + auditCount(2);
        assertEquals(1, auditCount);
    }

    @Test
    void lostRedisLockBeforeCommitStillReservesOnlyOnce() throws Exception {
        createOrder("alice", "alice-test", "tenant-a", 2);
        observation.loseLockAfterAudit.set(true);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = workers.submit(() -> reservationStatus(1));
            assertTrue(observation.lostLock.await(10, TimeUnit.SECONDS));
            lockProbe.watchSecond.set(true);
            Future<Integer> second = workers.submit(() -> reservationStatus(1));
            assertTrue(lockProbe.secondAcquired.await(10, TimeUnit.SECONDS));
            observation.allowCommit.countDown();
            assertEquals(200, first.get(15, TimeUnit.SECONDS));
            assertEquals(200, second.get(15, TimeUnit.SECONDS));
        } finally {
            observation.allowCommit.countDown();
            workers.shutdownNow();
        }
        expectAvailable(8);
        expectAuditCount(1, 1);
    }

    private List<Integer> raceReservations(long firstOrder, long secondOrder) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> first = workers.submit(() -> {
                start.await();
                return reservationStatus(firstOrder);
            });
            Future<Integer> second = workers.submit(() -> {
                start.await();
                return reservationStatus(secondOrder);
            });
            start.countDown();
            return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            workers.shutdownNow();
        }
    }

    private int reservationStatus(long orderId) throws Exception {
        return reserve("alice", "alice-test", "tenant-a", orderId)
                .andReturn().getResponse().getStatus();
    }

    private void setAvailable(int available) throws Exception {
        try (var connection = DriverManager.getConnection(tenantA.getJdbcUrl(), tenantA.getUsername(), tenantA.getPassword());
             var statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE inventory SET available = " + available + " WHERE product_id = 1");
        }
    }

    private void expectAvailable(int available) throws Exception {
        mvc.perform(get("/api/inventory/1").header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(available));
    }

    private void expectAuditCount(long orderId, int count) throws Exception {
        mvc.perform(get("/api/orders/{id}/audit", orderId)
                .header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(count));
    }

    private int auditCount(long orderId) throws Exception {
        String body = mvc.perform(get("/api/orders/{id}/audit", orderId)
                .header("Authorization", basic("alice", "alice-test"))
                .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.length()");
    }

    private void createOrder(String user, String password, String tenant, int quantity) throws Exception {
        createOrder(user, password, tenant, quantity, 1);
    }

    private void createOrder(String user, String password, String tenant, int quantity, int expectedId) throws Exception {
        mvc.perform(post("/api/orders").header("Authorization", basic(user, password))
                .header("X-Tenant-Id", tenant).contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":1,\"quantity\":" + quantity + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(expectedId));
    }

    private org.springframework.test.web.servlet.ResultActions reserve(String user, String password, String tenant, long id)
            throws Exception {
        return mvc.perform(post("/api/orders/{id}/reserve", id).header("Authorization", basic(user, password))
                .header("X-Tenant-Id", tenant));
    }

    private String basic(String username, String password) {
        String encoded = Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
        return "Basic " + encoded;
    }

    @TestConfiguration
    static class ObservationConfig {
        @Bean
        ObservationAspect observationAspect(AuditEventRepository events, RedissonClient redisson) {
            return new ObservationAspect(events, redisson);
        }

        @Bean
        LockProbeAspect lockProbeAspect() { return new LockProbeAspect(); }
    }

    @Aspect
    @Order(50)
    static class LockProbeAspect {
        final AtomicBoolean watchSecond = new AtomicBoolean();
        volatile CountDownLatch secondAcquired = new CountDownLatch(1);

        @Around("@annotation(com.example.multitenantaop.audit.AuditedAction)")
        Object observe(ProceedingJoinPoint joinPoint) throws Throwable {
            if (watchSecond.getAndSet(false)) secondAcquired.countDown();
            return joinPoint.proceed();
        }
    }

    @Aspect
    @Order(150)
    static class ObservationAspect {
        final AtomicBoolean failAfterAudit = new AtomicBoolean();
        final AtomicBoolean completedWithLock = new AtomicBoolean();
        final AtomicBoolean loseLockAfterAudit = new AtomicBoolean();
        volatile CountDownLatch lostLock = new CountDownLatch(1);
        volatile CountDownLatch allowCommit = new CountDownLatch(1);
        private final AuditEventRepository events;
        private final RedissonClient redisson;

        ObservationAspect(AuditEventRepository events, RedissonClient redisson) {
            this.events = events;
            this.redisson = redisson;
        }

        @Around("@annotation(com.example.multitenantaop.audit.AuditedAction)")
        Object observe(ProceedingJoinPoint joinPoint) throws Throwable {
            Object value = joinPoint.proceed();
            if (value instanceof ReservationResult result && result.newlyReserved()) {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(1, events.findByOrderIdOrderByOccurredAtAsc(result.order().id()).size());
                String lockKey = "lock:v1:" + com.example.multitenantaop.tenancy.TenantContext.get()
                        + ":order:" + result.order().id();
                assertTrue(redisson.getLock(lockKey).isHeldByCurrentThread());
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        completedWithLock.set(redisson.getLock(lockKey).isHeldByCurrentThread());
                    }
                });
                if (failAfterAudit.getAndSet(false)) throw new IllegalStateException("Forced rollback after audit");
                if (loseLockAfterAudit.getAndSet(false)) {
                    assertTrue(redisson.getLock(lockKey).forceUnlock());
                    lostLock.countDown();
                    assertTrue(allowCommit.await(10, TimeUnit.SECONDS));
                }
            }
            return value;
        }
    }
}
