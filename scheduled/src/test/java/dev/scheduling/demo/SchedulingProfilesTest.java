package dev.scheduling.demo;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class SchedulingProfilesTest {
    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withPropertyValues("spring.main.keep-alive=false")
            .withUserConfiguration(DemoApplication.class);

    @Test
    void springSchedulingIsTheDefaultEvenWithAnUnrelatedProfile() {
        application.withPropertyValues("spring.profiles.active=dev").run(context -> {
            assertThat(context).hasSingleBean(SpringScheduledJob.class);
            assertThat(context).doesNotHaveBean(XxlJobConfiguration.class);
        });
    }

    @Test
    void conflictingSchedulingProfilesFailStartup() {
        application.withPropertyValues("spring.profiles.active=spring-scheduled,xxl-job").run(context ->
                assertThat(context.getStartupFailure())
                        .isInstanceOf(IllegalStateException.class)
                        .hasStackTraceContaining("Activate only one scheduling profile"));
    }
}
