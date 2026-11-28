package com.xiaocaohub.earlybird;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 早八连坐联机服务端。
 *
 * 分层结构（与项目文档的架构图一一对应）：
 *   web/      接口层：REST 路由与错误响应
 *   security/ 认证层：JWT 签发与校验
 *   service/  业务规则层：宿舍/邀请码/连坐语义
 *   domain/   领域实体（JPA）
 *   repo/     存储层：Spring Data JPA 仓库
 */
@SpringBootApplication
@EnableScheduling
public class EarlybirdServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(EarlybirdServerApplication.class, args);
    }
}
