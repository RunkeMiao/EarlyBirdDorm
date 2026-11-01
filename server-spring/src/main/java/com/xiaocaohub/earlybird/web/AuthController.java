package com.xiaocaohub.earlybird.web;

import com.xiaocaohub.earlybird.repo.UserRepository;
import com.xiaocaohub.earlybird.service.DormService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 认证接口：注册 / 登录（公开），健康检查 */
@RestController
@RequestMapping("/api")
public class AuthController {

    private final DormService dormService;
    private final UserRepository users;

    public AuthController(DormService dormService, UserRepository users) {
        this.dormService = dormService;
        this.users = users;
    }

    public record RegisterRequest(String username, String nickname, String passwordHash) {
    }

    public record LoginRequest(String username, String passwordHash) {
    }

    @PostMapping("/register")
    public Dtos.AuthResponse register(@RequestBody RegisterRequest req) {
        return dormService.register(req.username(), req.nickname(), req.passwordHash());
    }

    @PostMapping("/login")
    public Dtos.AuthResponse login(@RequestBody LoginRequest req) {
        return dormService.login(req.username(), req.passwordHash());
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "users", users.count());
    }
}
