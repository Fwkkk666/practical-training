package edu.neu.portfolio.identity;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

interface AccountRepository extends JpaRepository<UserAccount, String> {
    @EntityGraph(attributePaths = "roles")
    Optional<UserAccount> findByUsername(String username);
}

@Service
class AccountDetailsService implements UserDetailsService {
    private final AccountRepository accounts;

    AccountDetailsService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public AccountDetails loadUserByUsername(String username) {
        var account = accounts.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Account unavailable"));
        var roles = account.roles.stream().sorted().toList();
        var permissions = roles.stream().flatMap(role -> role.permissions().stream()).distinct().toList();
        var current = new CurrentUser(account.id, account.username, account.displayName, roles, permissions);
        return new AccountDetails(current, account.passwordHash, account.enabled);
    }
}

final class AccountDetails extends User {
    private final CurrentUser current;

    AccountDetails(CurrentUser current, String passwordHash, boolean enabled) {
        super(current.username(), passwordHash, enabled, true, true, true,
                current.permissions().stream().map(SimpleGrantedAuthority::new).toList());
        this.current = current;
    }

    CurrentUser current() {
        return current;
    }
}
