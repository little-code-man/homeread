package com.homeread.module.user.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.user.dto.CreateUserRequest;
import com.homeread.module.user.dto.UserItemResponse;
import com.homeread.module.user.service.UserService;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "管理端-家人账号管理")
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserService userService;

    @Operation(summary = "查询全部账号列表")
    @GetMapping
    public ApiResponse<List<UserItemResponse>> listUsers() {
        return ApiResponse.ok(userService.listAllUsers());
    }

    @Operation(summary = "创建家人账号")
    @PostMapping
    public ApiResponse<UserItemResponse> createMember(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.ok(userService.createFamilyMember(request));
    }

    @Operation(summary = "启用或禁用账号")
    @PatchMapping("/{id}/enabled")
    public ApiResponse<Void> toggleEnabled(@PathVariable Long id, @RequestParam boolean enabled) {
        userService.updateEnabled(id, enabled, SecurityUtils.getCurrentUserId());
        return ApiResponse.ok();
    }

    @Operation(summary = "重置家人账号密码")
    @PostMapping("/{id}/reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(id, request.getNewPassword());
        return ApiResponse.ok();
    }

    @Data
    public static class ResetPasswordRequest {
        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 64, message = "密码长度为 6~64 位")
        private String newPassword;
    }
}
