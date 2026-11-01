package com.xiaocaohub.earlybird.service;

import com.xiaocaohub.earlybird.domain.AppUser;
import com.xiaocaohub.earlybird.domain.Dorm;
import com.xiaocaohub.earlybird.domain.DormMember;
import com.xiaocaohub.earlybird.repo.AlarmRecordRepository;
import com.xiaocaohub.earlybird.repo.ConfirmationRepository;
import com.xiaocaohub.earlybird.repo.DormMemberRepository;
import com.xiaocaohub.earlybird.repo.DormRepository;
import com.xiaocaohub.earlybird.repo.UserRepository;
import com.xiaocaohub.earlybird.security.JwtService;
import com.xiaocaohub.earlybird.web.ApiException;
import com.xiaocaohub.earlybird.web.Dtos;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 业务规则层：账号、宿舍、邀请码、成员关系、房主接任。
 * 事务边界在服务层；控制器只做参数收发。
 */
@Service
public class DormService {

    private static final String INVITE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final UserRepository users;
    private final DormRepository dorms;
    private final DormMemberRepository members;
    private final AlarmRecordRepository alarms;
    private final ConfirmationRepository confirmations;
    private final JwtService jwtService;
    private final SseHub sseHub;

    public DormService(UserRepository users, DormRepository dorms, DormMemberRepository members,
                       AlarmRecordRepository alarms, ConfirmationRepository confirmations,
                       JwtService jwtService, SseHub sseHub) {
        this.users = users;
        this.dorms = dorms;
        this.members = members;
        this.alarms = alarms;
        this.confirmations = confirmations;
        this.jwtService = jwtService;
        this.sseHub = sseHub;
    }

    // ============ 账号 ============

    @Transactional
    public Dtos.AuthResponse register(String username, String nickname, String passwordHash) {
        String name = trim(username);
        String nick = trim(nickname);
        if (name.length() < 3 || name.length() > 20) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户名需 3-20 个字符");
        }
        if (nick.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请填写昵称");
        }
        if (trim(passwordHash).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请填写密码");
        }
        if (users.existsByUsername(name)) {
            throw new ApiException(HttpStatus.CONFLICT, "该用户名已被注册");
        }
        AppUser user = new AppUser(UUID.randomUUID().toString(), name, nick,
                passwordHash, System.currentTimeMillis());
        users.save(user);
        return new Dtos.AuthResponse(toUser(user), jwtService.issue(user.getId()));
    }

    @Transactional(readOnly = true)
    public Dtos.AuthResponse login(String username, String passwordHash) {
        String name = trim(username);
        AppUser user = users.findByUsername(name)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误"));
        if (!user.getPasswordHash().equals(trim(passwordHash))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
        return new Dtos.AuthResponse(toUser(user), jwtService.issue(user.getId()));
    }

    @Transactional(readOnly = true)
    public Dtos.MeResponse me(String userId) {
        AppUser user = requireUser(userId);
        Dorm dorm = myDorm(userId);
        return new Dtos.MeResponse(
                toUser(user),
                dorm == null ? null : toDorm(dorm),
                dorm == null ? List.of() : myMembers(dorm.getId()));
    }

    // ============ 宿舍 ============

    @Transactional
    public Dtos.DormResponse createDorm(String userId, String name) {
        AppUser owner = requireUser(userId);
        String dormName = trim(name);
        if (dormName.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请填写宿舍名称");
        }
        if (dormName.length() > 30) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "宿舍名称过长");
        }
        String code = newInviteCode();
        Dorm dorm = new Dorm(UUID.randomUUID().toString(), dormName, code,
                userId, System.currentTimeMillis());
        dorms.save(dorm);
        DormMember member = new DormMember(dorm.getId(), userId, owner.getNickname(),
                true, System.currentTimeMillis());
        members.save(member);
        return new Dtos.DormResponse(toDorm(dorm), myMembers(dorm.getId()));
    }

    @Transactional
    public Dtos.DormResponse joinDorm(String userId, String inviteCode) {
        AppUser user = requireUser(userId);
        String code = trim(inviteCode).toUpperCase();
        if (code.length() != 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "邀请码为 6 位字符");
        }
        Dorm dorm = dorms.findByInviteCode(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "邀请码无效或宿舍不存在"));
        if (members.findByDormIdAndUserId(dorm.getId(), userId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "你已在该宿舍中");
        }
        DormMember member = new DormMember(dorm.getId(), userId, user.getNickname(),
                false, System.currentTimeMillis());
        members.save(member);
        List<Dtos.Member> memberList = myMembers(dorm.getId());
        sseHub.broadcast(dorm.getId(), "member_joined",
                java.util.Map.of("member", toMember(member), "members", memberList));
        return new Dtos.DormResponse(toDorm(dorm), memberList);
    }

    @Transactional
    public void leaveDorm(String userId) {
        requireUser(userId);
        Dorm dorm = myDorm(userId);
        if (dorm == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "你还没有加入宿舍");
        }
        members.deleteByDormIdAndUserId(dorm.getId(), userId);
        List<DormMember> rest = members.findByDormIdOrderByJoinedAtAsc(dorm.getId());
        if (rest.isEmpty()) {
            // 最后一人离开：宿舍解散，连带闹钟与确认记录清理
            alarms.deleteByDormId(dorm.getId());
            confirmations.deleteByDormId(dorm.getId());
            members.deleteByDormId(dorm.getId());
            dorms.delete(dorm);
            return;
        }
        String newOwnerId = dorm.getOwnerId();
        if (dorm.getOwnerId().equals(userId)) {
            // 房主退出：最早加入的成员接任
            DormMember next = rest.stream().min(Comparator.comparingLong(DormMember::getJoinedAt))
                    .orElseThrow();
            next.setOwner(true);
            members.save(next);
            dorm.setOwnerId(next.getUserId());
            dorms.save(dorm);
            newOwnerId = next.getUserId();
        }
        sseHub.broadcast(dorm.getId(), "member_left",
                java.util.Map.of("userId", userId, "members", myMembers(dorm.getId()),
                        "ownerId", newOwnerId));
    }

    @Transactional(readOnly = true)
    public Dtos.DormResponse getDorm(String dormId) {
        Dorm dorm = dorms.findById(dormId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "宿舍不存在"));
        return new Dtos.DormResponse(toDorm(dorm), myMembers(dorm.getId()));
    }

    // ============ 内部工具 ============

    public AppUser requireUser(String userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "请先登录"));
    }

    /** 我加入的宿舍（取最早加入的一个，与客户端语义一致） */
    public Dorm myDorm(String userId) {
        return members.findByUserId(userId).stream()
                .min(Comparator.comparingLong(DormMember::getJoinedAt))
                .map(m -> dorms.findById(m.getDormId()).orElse(null))
                .orElse(null);
    }

    public List<Dtos.Member> myMembers(String dormId) {
        return members.findByDormIdOrderByJoinedAtAsc(dormId).stream()
                .map(this::toMember)
                .toList();
    }

    private String newInviteCode() {
        StringBuilder sb = new StringBuilder(6);
        while (sb.length() < 6) {
            sb.append(INVITE_CHARS.charAt((int) (Math.random() * INVITE_CHARS.length())));
        }
        String code = sb.toString();
        return dorms.findByInviteCode(code).isPresent() ? newInviteCode() : code;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private Dtos.User toUser(AppUser u) {
        return new Dtos.User(u.getId(), u.getUsername(), u.getNickname());
    }

    private Dtos.Dorm toDorm(Dorm d) {
        return new Dtos.Dorm(d.getId(), d.getName(), d.getInviteCode(), d.getOwnerId(), d.getCreatedAt());
    }

    private Dtos.Member toMember(DormMember m) {
        return new Dtos.Member(m.getUserId(), m.getNickname(), m.isOwner(), m.getJoinedAt());
    }
}
