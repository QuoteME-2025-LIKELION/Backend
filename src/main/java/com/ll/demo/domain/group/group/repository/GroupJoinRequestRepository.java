package com.ll.demo.domain.group.group.repository;

import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupJoinRequest;
import com.ll.demo.domain.group.group.entity.InviteType;
import com.ll.demo.domain.group.group.entity.JoinStatus;
import com.ll.demo.domain.member.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;

import java.util.List;
import java.util.Optional;

public interface GroupJoinRequestRepository extends JpaRepository<GroupJoinRequest, Long> {
    // 사용자, 요청 중복 확인
    Optional<GroupJoinRequest> findByGroupAndRequesterAndStatus(Group group, Member requester, JoinStatus status);
    // 여부만 확인
    boolean existsByGroupAndRequesterAndStatus(Group group, Member requester, JoinStatus status);

    // 타입 구분 중복 확인
    boolean existsByGroupAndRequesterAndStatusAndType(Group group, Member requester, JoinStatus status, InviteType type);

    // 내게 온 대기 중인 초대 목록
    List<GroupJoinRequest> findAllByRequesterAndStatusAndType(Member requester, JoinStatus status, InviteType type);

    // 내가 보낸 대기 중인 가입 신청 목록
    List<GroupJoinRequest> findAllByRequesterAndStatusAndTypeOrderByCreateDateDesc(Member requester, JoinStatus status, InviteType type);

    // 그룹의 대기 중인 가입 요청 목록 (리더 확인용)
    List<GroupJoinRequest> findAllByGroupAndStatusAndType(Group group, JoinStatus status, InviteType type);

    // 특정 그룹에서 특정 그룹장이 보낸 대기 중인 초대 목록
    List<GroupJoinRequest> findAllByGroupAndInviterAndStatusAndType(Group group, Member inviter, JoinStatus status, InviteType type);

    // 특정 초대의 groupId + inviter + status + type 검증
    Optional<GroupJoinRequest> findByIdAndGroupAndInviterAndStatusAndType(Long id, Group group, Member inviter, JoinStatus status, InviteType type);

    // 차단 시 정리할 두 사람 사이의 대기 중 초대·가입 요청
    // 초대: 한쪽이 초대한 사람(inviter, 옛 데이터는 그룹장)이고 다른 쪽이 받은 사람
    // 가입 요청: 한쪽이 요청자이고 다른 쪽이 그 그룹의 그룹장
    @Query("""
            SELECT r FROM GroupJoinRequest r JOIN r.group g
            WHERE r.status = :pending AND (
                (r.type = :invite AND (
                    (r.requester = :a AND (r.inviter = :b OR (r.inviter IS NULL AND g.leader = :b)))
                    OR (r.requester = :b AND (r.inviter = :a OR (r.inviter IS NULL AND g.leader = :a)))))
                OR (r.type = :joinRequest AND (
                    (r.requester = :a AND g.leader = :b) OR (r.requester = :b AND g.leader = :a))))
            """)
    List<GroupJoinRequest> findPendingBetween(@Param("a") Member a, @Param("b") Member b,
                                              @Param("pending") JoinStatus pending,
                                              @Param("invite") InviteType invite,
                                              @Param("joinRequest") InviteType joinRequest);

    // 특정 그룹에서 이 회원의 대기 중 초대·가입 요청 (링크로 가입하면 정리)
    List<GroupJoinRequest> findAllByGroupAndRequesterAndStatus(Group group, Member requester, JoinStatus status);

    @Modifying
    @Query("DELETE FROM GroupJoinRequest r WHERE r.requester = :member OR r.inviter = :member")
    void deleteAllByMember(@Param("member") Member member);
}