package com.ll.demo.domain.poke.service;

import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.member.member.service.MemberAccessService;
import com.ll.demo.domain.notification.service.NotificationService;
import com.ll.demo.domain.poke.entity.Poke;
import com.ll.demo.domain.poke.repository.PokeRepository;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import com.ll.demo.global.time.KstTime;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PokeService {

    private final PokeRepository pokeRepository;
    private final MemberRepository memberRepository;
    private final NotificationService notificationService;
    private final FriendshipRepository friendshipRepository;
    private final MemberAccessService memberAccessService;
    private final QuoteRepository quoteRepository;
    private final KstTime kstTime;

    // 콕 찌르기: 같은 친구에게 하루(KST) 1회, 상대가 오늘 명언을 썼으면 거부
    @Transactional
    public boolean poke(Long senderId, Long receiverId) {
        if (senderId.equals(receiverId)) {
            throw new GlobalException(ErrorCode.SELF_POKE);
        }

        Member sender = memberRepository.findById(senderId)
                .orElseThrow(() -> new GlobalException(ErrorCode.MEMBER_NOT_FOUND));

        // 없는 회원·프로필 미완성·나를 차단한 회원 404, 내가 차단한 회원 403
        Member receiver = memberAccessService.getInteractableMember(sender, receiverId);

        if (!friendshipRepository.existsByMemberAndFriendAndStatus(sender, receiver, FriendshipStatus.ACCEPTED)) {
            throw new GlobalException(ErrorCode.NOT_FRIEND);
        }

        LocalDate today = kstTime.today();
        if (pokeRepository.existsBySenderIdAndReceiverIdAndPokeDate(senderId, receiverId, today)) {
            throw new GlobalException(ErrorCode.POKE_ALREADY_SENT_TODAY);
        }
        if (quoteRepository.existsByAuthorIdAndCreateDateBetween(receiverId, kstTime.startOfToday(), kstTime.endOfToday())) {
            throw new GlobalException(ErrorCode.RECEIVER_ALREADY_WROTE);
        }

        try {
            pokeRepository.saveAndFlush(Poke.builder()
                    .sender(sender)
                    .receiver(receiver)
                    .pokeDate(today)
                    .build());
        } catch (DataIntegrityViolationException e) {
            // 동시 요청: 앞선 요청이 먼저 저장됨 (sender, receiver, poke_date 유니크)
            throw new GlobalException(ErrorCode.POKE_ALREADY_SENT_TODAY);
        }

        notificationService.create(
                receiver,
                sender,
                "POKE",
                sender.getName() + "님이 콕 찔렀어요! 👋",
                sender.getId()
        );
        return true;
    }

    // 나를 찌른 횟수 조회
    public long countMyPokes(Long myId) {
        return pokeRepository.countByReceiverId(myId);
    }
}
