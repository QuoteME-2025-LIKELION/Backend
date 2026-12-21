package com.ll.demo.domain.notification.service;

import com.ll.demo.domain.block.service.BlockService;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.notification.dto.NotificationResponse;
import com.ll.demo.domain.notification.dto.NotificationSettingRequest;
import com.ll.demo.domain.notification.dto.NotificationSettingResponse;
import com.ll.demo.domain.notification.entity.Notification;
import com.ll.demo.domain.notification.entity.NotificationSetting;
import com.ll.demo.domain.notification.repository.NotificationRepository;
import com.ll.demo.domain.notification.repository.NotificationSettingRepository;
import com.ll.demo.domain.push.event.NotificationCreatedEvent;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.global.exceptions.GlobalException;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationSettingRepository notificationSettingRepository;
    private final QuoteRepository quoteRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final BlockService blockService;

    // 알림 타입 → 카테고리 매핑
    private static final Map<String, List<String>> CATEGORY_TYPES = Map.of(
            "GROUP",  List.of("GROUP_INVITE", "GROUP_JOIN_REQUEST", "GROUP_JOIN", "GROUP_ACCEPT", "GROUP_REJECT", "GROUP_LEAVE", "GROUP_MOTTO"),
            "FRIEND", List.of("FRIEND_REQUEST", "FRIEND_ACCEPTED", "FRIEND_REJECTED", "POKE"),
            "TAG",    List.of("TAG", "TAG_REQUEST", "TAG_ACCEPTED")
    );

    private static final Set<String> TAG_TYPES = Set.copyOf(CATEGORY_TYPES.get("TAG"));

    // 알림 타입 → 설정 카테고리 매핑
    private boolean isEnabled(NotificationSetting setting, String type) {
        return switch (type) {
            case "GROUP_INVITE", "GROUP_JOIN_REQUEST", "GROUP_JOIN", "GROUP_ACCEPT", "GROUP_REJECT", "GROUP_LEAVE", "GROUP_MOTTO" -> setting.isGroupEnabled();
            case "TAG", "TAG_REQUEST", "TAG_ACCEPTED" -> setting.isTagEnabled();
            case "POKE" -> setting.isFriendEnabled() && setting.isPokeEnabled();
            case "QUOTE_REMINDER" -> setting.isQuoteReminderEnabled();
            case "FRIEND_REQUEST", "FRIEND_ACCEPTED", "FRIEND_REJECTED" -> setting.isFriendEnabled();
            default -> true;
        };
    }

    @Transactional
    public void create(Member receiver, Member sender, String type, String message, Long targetId) {
        // 차단 관계(양방향)인 두 사람 사이에는 새 알림·푸시를 만들지 않음
        if (sender != null && blockService.isBlockedEitherWay(sender.getId(), receiver.getId())) {
            return;
        }

        // 수신자의 알림 설정 확인: 해당 카테고리가 off면 저장하지 않음
        boolean blocked = notificationSettingRepository.findByMember(receiver)
                .map(setting -> !isEnabled(setting, type))
                .orElse(false);
        if (blocked) return;

        Notification notification = Notification.builder()
                .receiver(receiver)
                .sender(sender)
                .type(type)
                .message(message)
                .targetId(targetId)
                .build();

        notificationRepository.save(notification);

        // 인앱 알림이 저장된 경우에만 푸시 (꺼진 카테고리는 위에서 걸러짐), 발송은 커밋 후
        eventPublisher.publishEvent(new NotificationCreatedEvent(
                notification.getId(), receiver.getId(), type, message, targetId));
    }

    // 알림 목록 조회 (전체 or 카테고리 or 특정 타입)
    public List<NotificationResponse> findMyNotifications(Long memberId, String category) {
        List<Notification> notifications;

        if (category == null || category.isBlank()) {
            // 전체 조회
            notifications = notificationRepository.findByReceiverIdOrderByCreateDateDesc(memberId);
        } else if (CATEGORY_TYPES.containsKey(category.toUpperCase())) {
            // 카테고리 기반 조회 (GROUP, FRIEND, TAG)
            List<String> types = CATEGORY_TYPES.get(category.toUpperCase());
            notifications = notificationRepository.findByReceiverIdAndTypeInOrderByCreateDateDesc(memberId, types);
        } else {
            // 특정 타입 정확 조회 (하위 호환)
            notifications = notificationRepository.findByReceiverIdAndTypeOrderByCreateDateDesc(memberId, category);
        }

        // 숨김 알림(좋아요·거절·노출 불가 발신자) 제외
        Set<Long> hiddenSenderIds = findHiddenSenderIds(memberId);
        notifications = notifications.stream()
                .filter(n -> NotificationVisibility.isVisible(n, hiddenSenderIds))
                .toList();

        Map<Long, LocalDate> quoteDates = findQuoteDates(notifications);

        return notifications.stream()
                .filter(n -> !hasQuoteTarget(n) || (n.getTargetId() != null && quoteDates.containsKey(n.getTargetId())))
                .map(n -> new NotificationResponse(n, isTagType(n) ? quoteDates.get(n.getTargetId()) : null))
                .toList();
    }

    private static boolean isTagType(Notification notification) {
        return notification.getType() != null && TAG_TYPES.contains(notification.getType());
    }

    private static boolean hasQuoteTarget(Notification notification) {
        return isTagType(notification) || "LIKE".equals(notification.getType());
    }

    private Map<Long, LocalDate> findQuoteDates(List<Notification> notifications) {
        Set<Long> quoteIds = notifications.stream()
                .filter(n -> hasQuoteTarget(n) && n.getTargetId() != null)
                .map(Notification::getTargetId)
                .collect(Collectors.toSet());

        if (quoteIds.isEmpty()) {
            return Map.of();
        }

        return quoteRepository.findAllById(quoteIds).stream()
                .collect(Collectors.toMap(Quote::getId, quote -> quote.getCreateDate().toLocalDate()));
    }
    
    @Transactional
    public void markAsRead(Long receiverId, Long notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new GlobalException("404", "알림을 찾을 수 없습니다."));

        if (!notification.getReceiver().getId().equals(receiverId)) {
            throw new GlobalException("403", "권한이 없습니다.");
        }

        notification.markAsRead();
    }

    // 전체 읽지 않은 알림 개수 (홈 화면 뱃지용). 목록에서 숨기는 알림은 세지 않음
    public long countUnread(Long memberId) {
        return notificationRepository.countVisibleUnread(
                memberId,
                NotificationVisibility.HIDDEN_TYPES,
                NotificationVisibility.GROUP_REJECT_TYPE,
                NotificationVisibility.INVITE_REJECTED_SUFFIX,
                NotificationVisibility.JOIN_REJECTED_SUFFIX,
                NotificationVisibility.inParam(findHiddenSenderIds(memberId)));
    }

    // 알림을 숨길 발신자 ID: 나와 차단 관계인 회원 (요청당 1회 조회)
    private Set<Long> findHiddenSenderIds(Long memberId) {
        return blockService.findBlockRelatedMemberIds(memberId);
    }

    // 읽지 않은 콕 찌르기 개수
    public long countUnreadByType(Long memberId, String type) {
        return notificationRepository.countByReceiverIdAndTypeAndReadDateIsNull(memberId, type);
    }

    // 알림 설정 조회 (없으면 기본값 반환)
    public NotificationSettingResponse getSetting(Member member) {
        return notificationSettingRepository.findByMember(member)
                .map(NotificationSettingResponse::from)
                .orElse(NotificationSettingResponse.defaults());
    }

    // 알림 설정 저장/수정
    @Transactional
    public NotificationSettingResponse updateSetting(Member member, NotificationSettingRequest req) {
        NotificationSetting setting = notificationSettingRepository.findByMember(member)
                .orElse(NotificationSetting.builder().member(member).build());

        LocalDateTime now = LocalDateTime.now(NotificationSetting.REMINDER_ZONE);
        LocalTime previousReminderTime = setting.effectiveQuoteReminderTime();
        boolean wasReminderEnabled = setting.isQuoteReminderEnabled();

        setting.setGroupEnabled(req.groupEnabled());
        setting.setFriendEnabled(req.friendEnabled());
        setting.setTagEnabled(req.tagEnabled());
        setting.setPokeEnabled(req.pokeEnabled());
        setting.setQuoteReminderEnabled(req.quoteReminderEnabled());
        setting.setMarketingEnabled(req.marketingEnabled());

        if (req.quoteReminderTime() != null) {
            setting.setQuoteReminderTime(req.quoteReminderTime());
        }

        LocalTime reminderTime = setting.effectiveQuoteReminderTime();
        boolean timeChanged = !previousReminderTime.equals(reminderTime);
        boolean reEnabled = !wasReminderEnabled && setting.isQuoteReminderEnabled();
        if ((timeChanged || reEnabled) && !reminderTime.isAfter(now.toLocalTime())) {
            setting.setLastQuoteReminderDate(now.toLocalDate());
        }

        notificationSettingRepository.save(setting);
        return NotificationSettingResponse.from(setting);
    }
}
