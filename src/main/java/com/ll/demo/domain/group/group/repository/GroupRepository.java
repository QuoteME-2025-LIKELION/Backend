package com.ll.demo.domain.group.group.repository;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.group.group.entity.Group;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GroupRepository extends JpaRepository<Group, Long> {
    //  그룹 자체를 조회
    List<Group> findByNameContainingIgnoreCase(String nameKeyword);

    List<Group> findAllByLeader(Member leader);

    // 정원 체크와 멤버 추가를 직렬화하기 위한 그룹 행 비관적 락 (SELECT ... FOR UPDATE)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query("SELECT g FROM Group g WHERE g.id = :id")
    Optional<Group> findByIdForUpdate(@Param("id") Long id);

    // 그룹명 중복: 앞뒤 공백 제거 + 대소문자 무시
    @Query("SELECT COUNT(g) > 0 FROM Group g WHERE LOWER(TRIM(g.name)) = LOWER(TRIM(:name))")
    boolean existsByNormalizedName(@Param("name") String name);
}