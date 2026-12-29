package dev.scheduling.demo;

import com.xxl.job.core.handler.annotation.XxlJob;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("xxl-job & !spring-scheduled")
class XxlJobHandler {
    private final DemoJob job;

    XxlJobHandler(DemoJob job) {
        this.job = job;
    }

    @XxlJob("demoJobHandler")
    public void run() {
        job.run("xxl-job");
    }
}
