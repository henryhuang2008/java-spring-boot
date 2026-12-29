package dev.scheduling.demo;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("!xxl-job")
class SpringScheduledJob {
    private final DemoJob job;

    SpringScheduledJob(DemoJob job) {
        this.job = job;
    }

    @Scheduled(initialDelay = 0, fixedDelayString = "${demo.spring.fixed-delay}")
    void run() {
        job.run("spring-scheduled");
    }
}
