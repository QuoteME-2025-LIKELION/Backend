package com.ll.demo.domain.notification.repository;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.notification.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    // 전체 알림 조회
    List<Notification> findByReceiverIdOrderByCreateDateDesc(Long receiverId);

    // 특정 타입의 알림만 조회
    List<Notification> findByReceiverIdAndTypeOrderByCreateDateDesc(Long receiverId, String type);

    // 카테고리(복수 타입) 알림 조회
    List<Notification> findByReceiverIdAndTypeInOrderByCreateDateDesc(Long receiverId, Collection<String> types);

    // 특정 타입의 읽지 않은 알림 개수
    long countByReceiverIdAndTypeAndReadDateIsNull(Long receiverId, String type);

    // 전체 읽지 않은 알림 개수
    long countByReceiverIdAndReadDateIsNull(Long receiverId);

    // 목록에 보이는 알림만 센 미읽음 개수 (NotificationVisibility와 같은 기준)
    @Query("""
            SELECT COUNT(n) FROM Notification n LEFT JOIN n.sender s
            WHERE n.receiver.id = :receiverId
              AND n.readDate IS NULL
              AND n.type NOT IN :hiddenTypes
              AND NOT (n.type = :groupRejectType
                       AND (n.message LIKE CONCAT('%', :inviteRejectedSuffix)
                            OR n.message LIKE CONCAT('%', :joinRejectedSuffix)))
              AND (s IS NULL OR (s.profileCompleted = true AND s.id NOT IN :hiddenSenderIds))
            """)
    long countVisibleUnread(@Param("receiverId") Long receiverId,
                            @Param("hiddenTypes") Collection<String> hiddenTypes,
                            @Param("groupRejectType") String groupRejectType,
                            @Param("inviteRejectedSuffix") String inviteRejectedSuffix,
                            @Param("joinRejectedSuffix") String joinRejectedSuffix,
                            @Param("hiddenSenderIds") Collection<Long> hiddenSenderIds);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.receiver = :member OR n.sender = :member")
    void deleteAllByMember(@Param("member") Member member);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.type IN ('LIKE', 'TAG', 'TAG_REQUEST', 'TAG_ACCEPTED') AND n.targetId IN (SELECT q.id FROM Quote q WHERE q.author = :author)")
    void deleteAllTargetingQuotesOf(@Param("author") Member author);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.type IN ('GROUP_INVITE', 'GROUP_JOIN_REQUEST', 'GROUP_JOIN') AND n.targetId = :groupId")
    void deleteAllTargetingGroup(@Param("groupId") Long groupId);

    // 링크로 그룹에 가입하면 그 그룹의 대기 중 초대(내가 받은)·가입 요청(내가 보낸) 알림 삭제
    @Modifying
    @Query("""
            DELETE FROM Notification n
            WHERE n.targetId = :groupId
              AND ((n.type = 'GROUP_INVITE' AND n.receiver = :member)
                OR (n.type = 'GROUP_JOIN_REQUEST' AND n.sender = :member))
            """)
    void deletePendingGroupRequestNotifications(@Param("member") Member member, @Param("groupId") Long groupId);

    // 신청 취소 시 상대에게 간 알림 삭제
    @Modifying
    @Query("DELETE FROM Notification n WHERE n.type = :type AND n.sender = :sender AND n.receiver = :receiver AND n.targetId = :targetId")
    void deleteSentNotification(@Param("type") String type, @Param("sender") Member sender,
                                @Param("receiver") Member receiver, @Param("targetId") Long targetId);
}