package com.homeread.module.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.exception.BusinessException;
import com.homeread.config.HomeReadProperties;
import com.homeread.module.auth.dto.*;
import com.homeread.module.user.entity.SysUser;
import com.homeread.module.user.mapper.SysUserMapper;
import com.homeread.security.JwtTokenProvider;
import com.homeread.security.LoginAttemptService;
import com.homeread.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final LoginAttemptService loginAttemptService;
    private final HomeReadProperties properties;

    public LoginResponse login(LoginRequest request, String clientIp) {
        String attemptKey = clientIp + ":" + request.getUsername();
        if (loginAttemptService.isBlocked(attemptKey)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "连续登录失败次数过多，请 15 分钟后再试");
        }

        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, request.getUsername())
        );
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            loginAttemptService.recordFailure(attemptKey);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }

        loginAttemptService.clear(attemptKey);
        user.setLastActiveAt(LocalDateTime.now());
        sysUserMapper.updateById(user);

        return buildLoginResponse(user);
    }

    public LoginResponse refresh(String refreshToken) {
        LoginUser parsed = jwtTokenProvider.parseRefreshToken(refreshToken);
        if (parsed == null) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
        SysUser user = sysUserMapper.selectById(parsed.getUserId());
        if (user == null || !Boolean.TRUE.equals(user.getEnabled())) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        return buildLoginResponse(user);
    }

    public UserProfileResponse getProfile(Long userId) {
        SysUser user = requireUser(userId);
        return toProfile(user);
    }

    public UserProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        SysUser user = requireUser(userId);
        user.setNickname(request.getNickname().trim());
        sysUserMapper.updateById(user);
        return toProfile(user);
    }

    public void updatePassword(Long userId, UpdatePasswordRequest request) {
        SysUser user = requireUser(userId);
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        sysUserMapper.updateById(user);
    }

    private SysUser requireUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private LoginResponse buildLoginResponse(SysUser user) {
        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getUsername(), user.getRole());
        String refreshToken = jwtTokenProvider.createRefreshToken(user.getId(), user.getUsername(), user.getRole());
        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(properties.getJwt().getAccessTokenExpireSeconds())
                .user(toProfile(user))
                .build();
    }

    private UserProfileResponse toProfile(SysUser user) {
        return UserProfileResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .role(user.getRole())
                .build();
    }
}
