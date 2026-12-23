package edu.neu.portfolio.identity;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("demo")
public class DemoAccounts implements ApplicationRunner {
    private record Account(String username, String name, Role role) {}

    private static final List<Account> ACCOUNTS = List.of(
            new Account("advisor1", "投顾一", Role.ADVISOR),
            new Account("advisor2", "投顾二", Role.ADVISOR),
            new Account("ops1", "运营初审", Role.OPS_REVIEWER),
            new Account("committee1", "投委会终审", Role.COMMITTEE_REVIEWER),
            new Account("customer1", "客户一", Role.CUSTOMER),
            new Account("customer2", "客户二", Role.CUSTOMER)
    );

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    DemoAccounts(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (var account : ACCOUNTS) {
            var id = UUID.randomUUID().toString();
            jdbc.update("""
                    INSERT INTO app_user (id, username, display_name, enabled, password_hash)
                    VALUES (?, ?, ?, TRUE, ?) ON DUPLICATE KEY UPDATE id = id
                    """, id, account.username(), account.name(), encoder.encode("PortfolioDemo26!"));
            jdbc.update("""
                    INSERT INTO app_user_role (user_id, role_code)
                    SELECT id, ? FROM app_user WHERE id = ?
                    """, account.role().name(), id);
        }
    }
}
