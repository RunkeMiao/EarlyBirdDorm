package com.xiaocaohub.earlybird.web;

import com.xiaocaohub.earlybird.service.DormService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import javax.sql.DataSource;

/** 认证接口：注册 / 登录（公开），健康检查 */
@RestController
@RequestMapping("/api")
public class AuthController {

    private final DormService dormService;
    private final DataSource dataSource;

    public AuthController(DormService dormService, DataSource dataSource) {
        this.dormService = dormService;
        this.dataSource = dataSource;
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
    public ResponseEntity<Map<String, Object>> health() {
        try (var connection = dataSource.getConnection()) {
            if (connection.isValid(2)) return ResponseEntity.ok(Map.of("ok", true));
        } catch (Exception ignored) {
            // 健康检查响应不返回数据库连接信息。
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("ok", false));
    }
}
