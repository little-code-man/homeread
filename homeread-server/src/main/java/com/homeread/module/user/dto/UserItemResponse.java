package com.homeread.module.user.dto;

import com.homeread.common.enums.UserRole;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class UserItemResponse {
    private Long id;
    private String username;
    private String nickname;
    private UserRole role;
    private Boolean enabled;
    private LocalDateTime lastActiveAt;
    private LocalDateTime createdAt;
}
