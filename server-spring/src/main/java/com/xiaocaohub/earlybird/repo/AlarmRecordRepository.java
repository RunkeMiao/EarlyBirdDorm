package com.xiaocaohub.earlybird.repo;

import com.xiaocaohub.earlybird.domain.AlarmRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AlarmRecordRepository extends JpaRepository<AlarmRecord, Long> {
    List<AlarmRecord> findByDormId(String dormId);
    void deleteByDormId(String dormId);
}
