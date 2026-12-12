package com.ecommerce.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.mapper.UserMapper;
import com.ecommerce.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {
    private final UserMapper users;
    @Value("${SHOP_ADMIN_PASSWORD:}")
    private String initialPassword;

    @Override
    public void run(ApplicationArguments args) {
        if (initialPassword.isBlank()) return;
        var existing = users.selectOne(Wrappers.<User>lambdaQuery().eq(User::getUsername,"admin"));
        if (existing != null) {
            if (existing.getRole() == null || existing.getRole().isBlank()) {
                existing.setRole("ADMIN");
                users.updateById(existing);
            }
            return;
        }
        var admin = new User();
        admin.setUsername("admin");
        admin.setStatus(1);
        admin.setRole("ADMIN");
        admin.setPassword(new BCryptPasswordEncoder().encode(initialPassword));
        try {
            users.insert(admin);
        } catch (DuplicateKeyException concurrentStart) {
            // The unique username index elects one initializer.
        }
    }
}
