package com.xiaocaohub.earlybird.web;

import com.xiaocaohub.earlybird.service.DormService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 宿舍接口：我的信息 / 创建 / 加入 / 退出 / 查询 */
@RestController
@RequestMapping("/api")
public class DormController {

    private final DormService dormService;

    public DormController(DormService dormService) {
        this.dormService = dormService;
    }

    public record NameRequest(String name) {
    }

    public record JoinRequest(String inviteCode) {
    }

    private String currentUserId() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    @GetMapping("/me")
    public Dtos.MeResponse me() {
        return dormService.me(currentUserId());
    }

    @PostMapping("/dorms")
    public Dtos.DormResponse create(@RequestBody NameRequest req) {
        return dormService.createDorm(currentUserId(), req.name());
    }

    @PostMapping("/dorms/join")
    public Dtos.DormResponse join(@RequestBody JoinRequest req) {
        return dormService.joinDorm(currentUserId(), req.inviteCode());
    }

    @PostMapping("/dorms/leave")
    public Dtos.OkResponse leave() {
        dormService.leaveDorm(currentUserId());
        return new Dtos.OkResponse(true);
    }

    @GetMapping("/dorms/{id}")
    public Dtos.DormResponse get(@PathVariable String id) {
        return dormService.getDorm(id, currentUserId());
    }
}
