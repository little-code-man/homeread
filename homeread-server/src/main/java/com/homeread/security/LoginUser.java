package com.homeread.security;

import com.homeread.common.enums.UserRole;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class LoginUser {
    private Long userId;
    private String username;
    private UserRole role;

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }
}
