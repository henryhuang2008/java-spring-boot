package dev.scheduling.demo;

import com.xxl.job.core.executor.impl.XxlJobSpringExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("xxl-job & !spring-scheduled")
class XxlJobConfiguration {
    @Bean
    XxlJobSpringExecutor xxlJobExecutor(
            @Value("${demo.xxl-job.admin-address}") String adminAddress,
            @Value("${demo.xxl-job.app-name}") String appName,
            @Value("${demo.xxl-job.access-token}") String accessToken,
            @Value("${demo.xxl-job.executor-address}") String executorAddress,
            @Value("${demo.xxl-job.executor-port}") int executorPort) {
        XxlJobSpringExecutor executor = new XxlJobSpringExecutor();
        executor.setAdminAddresses(adminAddress);
        executor.setAppname(appName);
        executor.setAccessToken(accessToken);
        executor.setAddress(executorAddress);
        executor.setPort(executorPort);
        executor.setLogPath("target/xxl-job-logs");
        executor.setLogRetentionDays(7);
        return executor;
    }
}
