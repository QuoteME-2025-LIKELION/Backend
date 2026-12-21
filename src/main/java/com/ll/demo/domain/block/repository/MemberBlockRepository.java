package com.ll.demo.domain.block.repository;

import com.ll.demo.domain.block.entity.MemberBlock;
import com.ll.demo.domain.member.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface MemberBlockRepository extends JpaRepository<MemberBlock, Long> {

    boolean existsByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    Optional<MemberBlock> findByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    @Query("""
            SELECT COUNT(b) > 0 FROM MemberBlock b
            WHERE (b.blocker.id = :a AND b.blocked.id = :b) OR (b.blocker.id = :b AND b.blocked.id = :a)
            """)
    boolean existsEitherWay(@Param("a") Long a, @Param("b") Long b);

    // 나와 차단 관계(내가 차단 + 나를 차단)인 상대 ID를 쿼리 1회로
    @Query("""
            SELECT CASE WHEN b.blocker.id = :memberId THEN b.blocked.id ELSE b.blocker.id END
            FROM MemberBlock b
            WHERE b.blocker.id = :memberId OR b.blocked.id = :memberId
            """)
    Set<Long> findRelatedMemberIds(@Param("memberId") Long memberId);

    @Query("SELECT b FROM MemberBlock b JOIN FETCH b.blocked WHERE b.blocker.id = :blockerId ORDER BY b.createDate DESC, b.id DESC")
    List<MemberBlock> findAllWithBlockedByBlockerId(@Param("blockerId") Long blockerId);

    @Modifying
    @Query("DELETE FROM MemberBlock b WHERE b.blocker = :member OR b.blocked = :member")
    void deleteAllByMember(@Param("member") Member member);
}
