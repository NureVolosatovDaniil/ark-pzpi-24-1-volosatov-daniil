package ua.nure.leaktrack;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import ua.nure.leaktrack.config.AdministratorBootstrap;
import ua.nure.leaktrack.service.AccountService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AdministratorBootstrapTests {
    private final AccountService accounts = mock(AccountService.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AdministratorBootstrap.class).withBean(AccountService.class, () -> accounts);

    @Test
    void bootstrapIsAbsentUnlessExplicitlyEnabled() {
        runner.run(context -> assertThat(context).doesNotHaveBean(AdministratorBootstrap.class));
        verifyNoInteractions(accounts);
    }

    @Test
    void enabledBootstrapUsesExternalConfiguration() {
        runner.withPropertyValues("leaktrack.bootstrap-admin.enabled=true",
                "leaktrack.bootstrap-admin.email=synthetic@example.invalid",
                "leaktrack.bootstrap-admin.password=Synthetic-only-password").run(context -> {
                    context.getBean(AdministratorBootstrap.class).run(mock(ApplicationArguments.class));
                    verify(accounts).bootstrap("synthetic@example.invalid", "Synthetic-only-password");
                });
    }
}