package com.homeread.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.enums.UserRole;
import com.homeread.module.book.entity.Category;
import com.homeread.module.book.mapper.CategoryMapper;
import com.homeread.module.user.entity.SysUser;
import com.homeread.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 首次启动自动初始化：存储目录、默认管理员账号与默认家庭书籍分类。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private final HomeReadProperties properties;
    private final SysUserMapper sysUserMapper;
    private final CategoryMapper categoryMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        initStorageDirs();
        initDefaultAdmin();
        initDefaultCategories();
    }

    private void initStorageDirs() throws Exception {
        Path root = Path.of(properties.getStorage().getRootDir()).toAbsolutePath().normalize();
        for (String sub : List.of("books", "covers", "apks", "tmp")) {
            Files.createDirectories(root.resolve(sub));
        }
        log.info("Storage directories ensured under {}", root);
    }

    private void initDefaultAdmin() {
        long adminCount = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, UserRole.ADMIN)
        );
        if (adminCount > 0) {
            return;
        }
        var cfg = properties.getInitAdmin();
        SysUser admin = new SysUser();
        admin.setUsername(cfg.getUsername());
        admin.setPasswordHash(passwordEncoder.encode(cfg.getPassword()));
        admin.setNickname(cfg.getNickname());
        admin.setRole(UserRole.ADMIN);
        admin.setEnabled(true);
        sysUserMapper.insert(admin);
        log.info("Initialized default admin account: username={}", cfg.getUsername());
    }

    private void initDefaultCategories() {
        if (categoryMapper.selectCount(null) > 0) {
            return;
        }
        List<String> defaults = List.of("文学小说", "历史社科", "实用生活", "技术资料", "其他");
        for (int i = 0; i < defaults.size(); i++) {
            Category category = new Category();
            category.setName(defaults.get(i));
            category.setSortOrder((i + 1) * 10);
            categoryMapper.insert(category);
        }
        log.info("Initialized {} default book categories", defaults.size());
    }
}
