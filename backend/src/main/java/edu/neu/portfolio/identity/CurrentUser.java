package edu.neu.portfolio.identity;

import java.io.Serializable;
import java.util.List;

public record CurrentUser(String id, String username, String displayName,
                          List<Role> roles, List<String> permissions) implements Serializable {
    public CurrentUser {
        roles = List.copyOf(roles);
        permissions = List.copyOf(permissions);
    }

    public boolean hasPermission(String permission) {
        return permissions.contains(permission);
    }
}
