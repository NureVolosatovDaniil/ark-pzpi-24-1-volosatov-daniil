package ua.nure.leaktrack.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import ua.nure.leaktrack.service.AccountService;

@Component
@ConditionalOnProperty(prefix = "leaktrack.bootstrap-admin", name = "enabled", havingValue = "true")
public class AdministratorBootstrap implements ApplicationRunner {
    private final AccountService accounts;
    private final String email;
    private final String password;
    public AdministratorBootstrap(AccountService accounts,
            @Value("${leaktrack.bootstrap-admin.email:}") String email,
            @Value("${leaktrack.bootstrap-admin.password:}") String password) {
        this.accounts = accounts;
        this.email = email;
        this.password = password;
    }
    @Override
    public void run(ApplicationArguments arguments) { accounts.bootstrap(email, password); }
}