package com.xiaocaohub.earlybird.repo;

import com.xiaocaohub.earlybird.domain.DormMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DormMemberRepository extends JpaRepository<DormMember, Long> {
    List<DormMember> findByDormIdOrderByJoinedAtAsc(String dormId);
    Optional<DormMember> findByDormIdAndUserId(String dormId, String userId);
    List<DormMember> findByUserId(String userId);
    void deleteByDormIdAndUserId(String dormId, String userId);
    void deleteByDormId(String dormId);
}
