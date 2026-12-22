package edu.neu.portfolio.identity;

import jakarta.persistence.*;
import java.util.Set;

@Entity
@Table(name = "app_user")
class UserAccount {
    @Id
    @Column(length = 36, columnDefinition = "char(36)")
    String id;

    @Column(nullable = false, length = 64)
    String username;

    @Column(nullable = false, length = 100)
    String displayName;

    @Column(nullable = false)
    boolean enabled;

    @Column(nullable = false)
    String passwordHash;

    @ElementCollection
    @CollectionTable(name = "app_user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role_code", nullable = false, length = 32, columnDefinition = "varchar(32)")
    @Enumerated(EnumType.STRING)
    Set<Role> roles;

    protected UserAccount() {}
}
