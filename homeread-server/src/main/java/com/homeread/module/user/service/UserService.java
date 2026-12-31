package com.homeread.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.enums.UserRole;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.user.dto.CreateUserRequest;
import com.homeread.module.user.dto.UserItemResponse;
import com.homeread.module.user.entity.SysUser;
import com.homeread.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;

    public List<UserItemResponse> listAllUsers() {
        return sysUserMapper.selectList(new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId))
                .stream()
                .map(this::toItem)
                .toList();
    }

    public UserItemResponse createFamilyMember(CreateUserRequest req) {
        long exists = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, req.getUsername().trim())
        );
        if (exists > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该用户名已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(req.getUsername().trim());
        user.setNickname(req.getNickname().trim());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setRole(UserRole.MEMBER);
        user.setEnabled(true);
        sysUserMapper.insert(user);
        return toItem(user);
    }

    public void updateEnabled(Long userId, boolean enabled, Long operatorId) {
        if (userId.equals(operatorId) && !enabled) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能禁用当前管理员账号");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        user.setEnabled(enabled);
        sysUserMapper.updateById(user);
    }

    public void resetPassword(Long userId, String newPassword) {
        if (newPassword == null || newPassword.length() < 6 || newPassword.length() > 64) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码长度需在 6~64 位之间");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        sysUserMapper.updateById(user);
    }

    private UserItemResponse toItem(SysUser u) {
        return UserItemResponse.builder()
                .id(u.getId())
                .username(u.getUsername())
                .nickname(u.getNickname())
                .role(u.getRole())
                .enabled(u.getEnabled())
                .lastActiveAt(u.getLastActiveAt())
                .createdAt(u.getCreatedAt())
                .build();
    }
}
