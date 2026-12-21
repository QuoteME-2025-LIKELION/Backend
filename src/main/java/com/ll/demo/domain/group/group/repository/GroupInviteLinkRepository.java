package com.ll.demo.domain.group.group.repository;

import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupInviteLink;
import com.ll.demo.domain.member.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GroupInviteLinkRepository extends JpaRepository<GroupInviteLink, Long> {

    Optional<GroupInviteLink> findByToken(String token);

    // 그룹의 활성(revoked=false) 링크 (새 링크 생성·링크 비활성화 시 revoked 처리)
    List<GroupInviteLink> findAllByGroupAndRevokedFalse(Group group);

    // 그룹 삭제 시 그 그룹의 링크 삭제 (삭제된 그룹의 토큰은 404)
    @Modifying
    @Query("DELETE FROM GroupInviteLink l WHERE l.group = :group")
    void deleteAllByGroup(@Param("group") Group group);

    // 회원 탈퇴 시 그 회원이 만든 링크 삭제
    @Modifying
    @Query("DELETE FROM GroupInviteLink l WHERE l.createdBy = :member")
    void deleteAllByCreatedBy(@Param("member") Member member);
}
