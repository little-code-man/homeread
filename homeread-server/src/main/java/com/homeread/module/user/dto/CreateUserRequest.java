package com.homeread.module.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateUserRequest {

    @NotBlank(message = "账号不能为空")
    @Size(min = 3, max = 32, message = "账号长度为 3~32 位")
    private String username;

    @NotBlank(message = "昵称不能为空")
    @Size(max = 32, message = "昵称不能超过 32 位")
    private String nickname;

    @NotBlank(message = "初始密码不能为空")
    @Size(min = 6, max = 64, message = "密码长度为 6~64 位")
    private String password;
}
