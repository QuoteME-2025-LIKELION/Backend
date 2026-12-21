package com.ll.demo.domain.poke.poke.service;

import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.member.member.service.MemberAccessService;
import com.ll.demo.domain.notification.service.NotificationService;
import com.ll.demo.domain.poke.entity.Poke;
import com.ll.demo.domain.poke.repository.PokeRepository;
import com.ll.demo.domain.poke.service.PokeService;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import com.ll.demo.global.time.KstTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PokeServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    @Mock private PokeRepository pokeRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private NotificationService notificationService;
    @Mock private FriendshipRepository friendshipRepository;
    @Mock private QuoteRepository quoteRepository;
    @Mock private com.ll.demo.domain.block.service.BlockService blockService;

    private PokeService pokeService;

    private Member sender;
    private Member receiver;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(15, 0).atZone(KstTime.ZONE).toInstant(), KstTime.ZONE);
        pokeService = new PokeService(pokeRepository, memberRepository, notificationService, friendshipRepository,
                new MemberAccessService(memberRepository, blockService), quoteRepository, new KstTime(clock));

        sender = Member.builder().nickname("보내는이").email("sender@test.com").build();
        ReflectionTestUtils.setField(sender, "id", 1L);

        receiver = Member.builder().nickname("받는이").email("receiver@test.com").build();
        ReflectionTestUtils.setField(receiver, "id", 2L);
    }

    private void givenFriends() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(receiver));
        when(friendshipRepository.existsByMemberAndFriendAndStatus(sender, receiver, FriendshipStatus.ACCEPTED)).thenReturn(true);
    }

    private void assertErrorCode(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(GlobalException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(expected);
                    assertThat(ex.getRsData().getStatusCode()).isEqualTo(expected.getStatus());
                });
    }

    @Test
    @DisplayName("성공: 오늘(KST) 날짜로 저장되고 알림이 생성된다")
    void poke_Success() {
        givenFriends();

        boolean result = pokeService.poke(1L, 2L);

        assertThat(result).isTrue();
        ArgumentCaptor<Poke> captor = ArgumentCaptor.forClass(Poke.class);
        verify(pokeRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getPokeDate()).isEqualTo(TODAY);
        verify(notificationService, times(1)).create(
                eq(receiver), eq(sender), eq("POKE"),
                argThat(msg -> msg.contains(sender.getName()) && msg.contains("콕 찔렀어요")), eq(1L));
    }

    @Test
    @DisplayName("실패: 자기 자신 → 400 SELF_POKE, 저장·알림 없음")
    void poke_Fail_Self() {
        assertErrorCode(() -> pokeService.poke(1L, 1L), ErrorCode.SELF_POKE);
        verifyNoInteractions(pokeRepository, notificationService);
    }

    @Test
    @DisplayName("실패: 없는 회원 → 404 MEMBER_NOT_FOUND")
    void poke_Fail_MemberNotFound() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertErrorCode(() -> pokeService.poke(1L, 99L), ErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    @DisplayName("실패: 친구가 아니면 403 NOT_FRIEND, 저장·알림 없음")
    void poke_Fail_NotFriend() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(memberRepository.findById(2L)).thenReturn(Optional.of(receiver));
        when(friendshipRepository.existsByMemberAndFriendAndStatus(sender, receiver, FriendshipStatus.ACCEPTED)).thenReturn(false);

        assertErrorCode(() -> pokeService.poke(1L, 2L), ErrorCode.NOT_FRIEND);
        verify(pokeRepository, never()).saveAndFlush(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("실패: 오늘 이미 보냈으면 409 POKE_ALREADY_SENT_TODAY")
    void poke_Fail_AlreadySent() {
        givenFriends();
        when(pokeRepository.existsBySenderIdAndReceiverIdAndPokeDate(1L, 2L, TODAY)).thenReturn(true);

        assertErrorCode(() -> pokeService.poke(1L, 2L), ErrorCode.POKE_ALREADY_SENT_TODAY);
        verify(pokeRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("실패: 받는 사람이 오늘(KST) 명언을 썼으면 409 RECEIVER_ALREADY_WROTE")
    void poke_Fail_ReceiverWrote() {
        givenFriends();
        when(quoteRepository.existsByAuthorIdAndCreateDateBetween(eq(2L),
                eq(TODAY.atStartOfDay()), any(LocalDateTime.class))).thenReturn(true);

        assertErrorCode(() -> pokeService.poke(1L, 2L), ErrorCode.RECEIVER_ALREADY_WROTE);
        verify(pokeRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("동시 요청: 유니크 제약 위반은 409 POKE_ALREADY_SENT_TODAY로 바뀌고 알림 없음")
    void poke_UniqueViolation_409() {
        givenFriends();
        when(pokeRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertErrorCode(() -> pokeService.poke(1L, 2L), ErrorCode.POKE_ALREADY_SENT_TODAY);
        verifyNoInteractions(notificationService);
    }
}
