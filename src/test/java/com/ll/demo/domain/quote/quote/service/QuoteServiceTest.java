package com.ll.demo.domain.quote.quote.service;

import com.ll.demo.global.dto.PagedResponse;
import com.ll.demo.global.exceptions.GlobalException;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.notification.service.NotificationService;
import com.ll.demo.domain.quote.dto.QuoteDetailResponse;
import com.ll.demo.domain.quote.dto.QuoteListDto;
import com.ll.demo.domain.quote.dto.QuoteResponse;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.entity.QuoteTag;
import com.ll.demo.domain.quote.entity.QuoteTagRequest;
import com.ll.demo.domain.quote.entity.TagRequestStatus;
import com.ll.demo.domain.quote.repository.BookmarkRepository;
import com.ll.demo.domain.quote.repository.QuoteLikeRepository;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.domain.quote.repository.QuoteTagRepository;
import com.ll.demo.domain.quote.repository.QuoteTagRequestRepository;
import com.ll.demo.domain.quote.service.QuoteService;
import com.ll.demo.global.gemini.GeminiService;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.entity.Group;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.ArgumentCaptor;

import java.time.YearMonth;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class QuoteServiceTest {

    @Mock private QuoteRepository quoteRepository;
    @Mock private QuoteLikeRepository quoteLikeRepository;
    @Mock private BookmarkRepository bookmarkRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private QuoteTagRequestRepository quoteTagRequestRepository;
    @Mock private QuoteTagRepository quoteTagRepository;
    @Mock private NotificationService notificationService;
    @Mock private FriendshipRepository friendshipRepository;
    @Mock private GroupMemberRepository groupMemberRepository;
    @Mock private com.ll.demo.domain.group.group.repository.GroupRepository groupRepository;
    @Mock private GeminiService geminiService;
    @Mock private com.ll.demo.domain.block.service.BlockService blockService;
    @Mock private com.ll.demo.domain.report.repository.QuoteReportRepository quoteReportRepository;
    @Mock private com.ll.demo.domain.poke.repository.PokeRepository pokeRepository;

    private Member sender;
    private Quote likedQuote;

    @InjectMocks
    private QuoteService quoteService;

    private Member liker;
    private Member author;
    private Quote testQuote;
    private Member requester;
    private QuoteTagRequest request;

    // 실제 노출 규칙(MemberAccessService)을 mock 저장소 위에서 사용
    @BeforeEach
    void wireMemberAccessService() {
        ReflectionTestUtils.setField(quoteService, "memberAccessService",
                new com.ll.demo.domain.member.member.service.MemberAccessService(memberRepository, blockService));
        ReflectionTestUtils.setField(quoteService, "kstTime",
                new com.ll.demo.global.time.KstTime(java.time.Clock.system(com.ll.demo.global.time.KstTime.ZONE)));
    }

    @BeforeEach
    void setUp() {
        // 현재 로그인 사용자
        sender = Member.builder()
                .nickname("로그인유저")
                .build();
        ReflectionTestUtils.setField(sender, "id", 1L);

        // 좋아요한 사람
        liker = Member.builder()
                .nickname("좋아요요정")
                .build();
        ReflectionTestUtils.setField(liker, "id", 1L);

        // 글 작성자
        author = Member.builder()
                .nickname("작성자")
                .birthYear("1995")
                .build();
        ReflectionTestUtils.setField(author, "id", 2L);

        // 태그 요청한 사람
        requester = Member.builder()
                .nickname("요청자")
                .build();
        ReflectionTestUtils.setField(requester, "id", 3L);

        // 테스트용 명언
        testQuote = Quote.builder()
                .author(author)
                .content("테스트 명언")
                .build();
        ReflectionTestUtils.setField(testQuote, "id", 100L);
        ReflectionTestUtils.setField(testQuote, "createDate", LocalDateTime.now());

        likedQuote = testQuote;

        // 태그해줘
        request = QuoteTagRequest.builder()
                .quote(testQuote)
                .requester(requester)
                .status(TagRequestStatus.PENDING)
                .build();
        ReflectionTestUtils.setField(request, "id", 200L);
    }

    @Test
    @DisplayName("성공: 내가 좋아요를 누른 명언 목록이 정확히 DTO로 변환되어 반환되어야 한다")
    void findLikedQuotes_Success() {
        when(quoteRepository.findQuotesLikedByMember(1L)).thenReturn(List.of(likedQuote));

        List<QuoteResponse> result = quoteService.findLikedQuotes(1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo(100L);
        assertThat(result.get(0).authorName()).isEqualTo("작성자");

        verify(quoteRepository, times(1)).findQuotesLikedByMember(1L);
    }

    @Test
    @DisplayName("성공: 좋아요를 누르면 데이터가 저장되고 작성자에게 알림이 가야 한다")
    void likeQuote_Success_WithNotification() {
        when(quoteRepository.findById(100L)).thenReturn(Optional.of(testQuote));
        when(quoteLikeRepository.existsByQuoteAndMember(testQuote, liker)).thenReturn(false);

        quoteService.likeQuote(liker, 100L);

        verify(quoteLikeRepository, times(1)).save(any());

        verify(notificationService, times(1)).create(
                eq(author),
                eq(liker),
                eq("LIKE"),
                contains("좋아합니다"),
                eq(100L)
        );
    }

    @Test
    @DisplayName("성공: 수락 시 상태가 ACCEPTED로 변하고 QuoteTag가 생성되어야 한다")
    void acceptTagRequest_Success() {
        Member author = Member.builder().nickname("작성자").build();
        ReflectionTestUtils.setField(author, "id", 1L);

        Member requester = Member.builder().nickname("요청자").build();
        ReflectionTestUtils.setField(requester, "id", 3L);

        Quote quote = Quote.builder().author(author).build();
        ReflectionTestUtils.setField(quote, "id", 10L);

        QuoteTagRequest pendingRequest = QuoteTagRequest.builder()
                .quote(quote)
                .requester(requester)
                .status(TagRequestStatus.PENDING)
                .build();
        ReflectionTestUtils.setField(pendingRequest, "id", 100L);

        when(quoteTagRequestRepository.findById(100L)).thenReturn(Optional.of(pendingRequest));

        quoteService.acceptTagRequest(1L, 100L);

        assertThat(pendingRequest.getStatus()).isEqualTo(TagRequestStatus.ACCEPTED);
        verify(quoteTagRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("성공: 특정 날짜 조회 시 내 글과 타인의 글(좋아요/친구 포함)이 정확히 매핑되어야 한다")
    void getQuoteList_Detailed_Success() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        Member friend = Member.builder().nickname("친구닉네임").build();
        ReflectionTestUtils.setField(friend, "id", 2L);

        Quote myQuote = Quote.builder().author(sender).content("내 명언").summary("내 요약").build();
        ReflectionTestUtils.setField(myQuote, "id", 10L);
        ReflectionTestUtils.setField(myQuote, "createDate", LocalDateTime.now());

        Quote friendQuote = Quote.builder().author(friend).content("친구 명언").summary("친구 요약").build();
        ReflectionTestUtils.setField(friendQuote, "id", 11L);
        ReflectionTestUtils.setField(friendQuote, "createDate", LocalDateTime.now());

        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(myQuote, friendQuote));
        when(quoteLikeRepository.findLikedQuoteIds(any(), any())).thenReturn(java.util.Set.of(11L));
        when(friendshipRepository.findAllByMemberAndStatus(sender, com.ll.demo.domain.friendship.friendship.type.FriendshipStatus.ACCEPTED)).thenReturn(List.of(
                com.ll.demo.domain.friendship.friendship.entity.Friendship.builder()
                        .member(sender)
                        .friend(friend)
                        .status(com.ll.demo.domain.friendship.friendship.type.FriendshipStatus.ACCEPTED)
                        .build()
        ));
        when(bookmarkRepository.findBookmarkedQuoteIds(any(), any())).thenReturn(java.util.Set.of(10L));

        QuoteListDto result = quoteService.getQuoteList(sender, testDate, null);

        assertThat(result.myQuotes()).hasSize(1);
        assertThat(result.myQuotes().get(0).id()).isEqualTo(10L);
        assertThat(result.myQuotes().get(0).isBookmarked()).isTrue();

        assertThat(result.otherQuotes()).hasSize(1);
        QuoteDetailResponse other = result.otherQuotes().get(0);
        assertThat(other.isLiked()).isTrue();
        assertThat(other.isFriendQuote()).isTrue();
        assertThat(other.content()).isEqualTo("친구 요약");
        assertThat(result.unwrittenMembers()).isEmpty();
    }

    @Test
    @DisplayName("unwrittenMembers: 그룹 일부만 작성한 경우 미작성자만 반환해야 한다")
    void getQuoteList_UnwrittenMembers_PartialGroup() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        // 그룹, 멤버 생성
        com.ll.demo.domain.group.group.entity.Group group = com.ll.demo.domain.group.group.entity.Group.builder().name("g").build();
        ReflectionTestUtils.setField(group, "id", 10L);

        Member memberA = Member.builder().nickname("A").build(); ReflectionTestUtils.setField(memberA, "id", 1L); // current user (sender)
        Member memberB = Member.builder().nickname("B").build(); ReflectionTestUtils.setField(memberB, "id", 2L); // wrote
        Member memberC = Member.builder().nickname("C").build(); ReflectionTestUtils.setField(memberC, "id", 3L); // unwritten

        // group members include sender, B, C
        com.ll.demo.domain.group.group.entity.GroupMember gmA = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(memberA).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmB = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(memberB).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmC = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(memberC).build();

        when(groupRepository.findById(10L)).thenReturn(java.util.Optional.of(group));
        when(groupMemberRepository.findByGroup(group)).thenReturn(List.of(gmA, gmB, gmC));

        // quotes: only memberB wrote
        Quote quoteB = Quote.builder().author(memberB).content("b").summary("b").build(); ReflectionTestUtils.setField(quoteB, "id", 100L); ReflectionTestUtils.setField(quoteB, "createDate", LocalDateTime.now());
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(quoteB));

        // call as currentUser = memberA
        QuoteListDto result = quoteService.getQuoteList(memberA, testDate, 10L);

        // unwritten should contain memberC only (memberA excluded)
        assertThat(result.unwrittenMembers()).hasSize(1);
        assertThat(result.unwrittenMembers().get(0).memberId()).isEqualTo(3L);
    }

    @Test
    @DisplayName("unwrittenMembers: 친구 대상에서 친구가 없으면 빈 리스트 반환")
    void getQuoteList_FriendTarget_NoFriends_ReturnsEmpty() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of());

        QuoteListDto result = quoteService.getQuoteList(sender, testDate, null);

        assertThat(result.unwrittenMembers()).isEmpty();
    }

    private List<com.ll.demo.domain.friendship.friendship.entity.Friendship> acceptedFriendships(Member me, Member... friends) {
        return java.util.Arrays.stream(friends)
                .map(f -> com.ll.demo.domain.friendship.friendship.entity.Friendship.builder()
                        .member(me)
                        .friend(f)
                        .status(com.ll.demo.domain.friendship.friendship.type.FriendshipStatus.ACCEPTED)
                        .build())
                .toList();
    }

    @Test
    @DisplayName("unwrittenMembers: 친구 대상에서 작성하지 않은 친구만 memberId, nickname, profileImage와 함께 반환한다")
    void getQuoteList_FriendTarget_ReturnsOnlyUnwrittenFriends() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        Member friendB = Member.builder().nickname("B").build(); ReflectionTestUtils.setField(friendB, "id", 2L);
        Member friendC = Member.builder().nickname("C").build(); ReflectionTestUtils.setField(friendC, "id", 3L);
        ReflectionTestUtils.setField(friendC, "profileImage", "c.png");

        when(friendshipRepository.findAllByMemberAndStatus(sender, com.ll.demo.domain.friendship.friendship.type.FriendshipStatus.ACCEPTED))
                .thenReturn(acceptedFriendships(sender, friendB, friendC));

        Quote quoteB = Quote.builder().author(friendB).content("b").summary("b").build();
        ReflectionTestUtils.setField(quoteB, "id", 100L);
        ReflectionTestUtils.setField(quoteB, "createDate", LocalDateTime.now());
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(quoteB));

        QuoteListDto result = quoteService.getQuoteList(sender, testDate, null);

        assertThat(result.unwrittenMembers()).hasSize(1);
        assertThat(result.unwrittenMembers().get(0).memberId()).isEqualTo(3L);
        assertThat(result.unwrittenMembers().get(0).nickname()).isEqualTo("C");
        assertThat(result.unwrittenMembers().get(0).profileImage()).isEqualTo("c.png");
    }

    @Test
    @DisplayName("unwrittenMembers: 닉네임이 같은 친구도 memberId로 구분해 작성한 친구는 제외한다")
    void getQuoteList_FriendTarget_DuplicateNicknames_DistinguishedByMemberId() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        Member friendB = Member.builder().nickname("동명").build(); ReflectionTestUtils.setField(friendB, "id", 2L);
        Member friendC = Member.builder().nickname("동명").build(); ReflectionTestUtils.setField(friendC, "id", 3L);

        when(friendshipRepository.findAllByMemberAndStatus(sender, com.ll.demo.domain.friendship.friendship.type.FriendshipStatus.ACCEPTED))
                .thenReturn(acceptedFriendships(sender, friendB, friendC));

        Quote quoteB = Quote.builder().author(friendB).content("b").summary("b").build();
        ReflectionTestUtils.setField(quoteB, "id", 100L);
        ReflectionTestUtils.setField(quoteB, "createDate", LocalDateTime.now());
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(quoteB));

        QuoteListDto result = quoteService.getQuoteList(sender, testDate, null);

        assertThat(result.unwrittenMembers()).hasSize(1);
        assertThat(result.unwrittenMembers().get(0).memberId()).isEqualTo(3L);
    }

    @Test
    @DisplayName("unwrittenMembers: 그룹의 모든 대상자가 작성한 경우 빈 리스트")
    void getQuoteList_AllWrote_ShouldBeEmpty() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        com.ll.demo.domain.group.group.entity.Group group = com.ll.demo.domain.group.group.entity.Group.builder().name("g").build();
        ReflectionTestUtils.setField(group, "id", 20L);

        Member a = Member.builder().nickname("A").build(); ReflectionTestUtils.setField(a, "id", 1L);
        Member b = Member.builder().nickname("B").build(); ReflectionTestUtils.setField(b, "id", 2L);
        Member c = Member.builder().nickname("C").build(); ReflectionTestUtils.setField(c, "id", 3L);

        com.ll.demo.domain.group.group.entity.GroupMember gmA = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(a).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmB = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(b).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmC = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(c).build();

        when(groupRepository.findById(20L)).thenReturn(java.util.Optional.of(group));
        when(groupMemberRepository.findByGroup(group)).thenReturn(List.of(gmA, gmB, gmC));

        Quote qa = Quote.builder().author(a).content("a").build(); ReflectionTestUtils.setField(qa, "id", 201L); ReflectionTestUtils.setField(qa, "createDate", LocalDateTime.now());
        Quote qb = Quote.builder().author(b).content("b").build(); ReflectionTestUtils.setField(qb, "id", 202L); ReflectionTestUtils.setField(qb, "createDate", LocalDateTime.now());
        Quote qc = Quote.builder().author(c).content("c").build(); ReflectionTestUtils.setField(qc, "id", 203L); ReflectionTestUtils.setField(qc, "createDate", LocalDateTime.now());
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(qa, qb, qc));

        QuoteListDto result = quoteService.getQuoteList(a, testDate, 20L);
        assertThat(result.unwrittenMembers()).isEmpty();
    }

    @Test
    @DisplayName("unwrittenMembers: 아무도 작성하지 않은 경우 현재 사용자 제외한 모두 반환")
    void getQuoteList_NoneWrote_AllUnwrittenExceptCurrent() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        com.ll.demo.domain.group.group.entity.Group group = com.ll.demo.domain.group.group.entity.Group.builder().name("g").build();
        ReflectionTestUtils.setField(group, "id", 30L);

        Member a = Member.builder().nickname("A").build(); ReflectionTestUtils.setField(a, "id", 1L);
        Member b = Member.builder().nickname("B").build(); ReflectionTestUtils.setField(b, "id", 2L);
        Member c = Member.builder().nickname("C").build(); ReflectionTestUtils.setField(c, "id", 3L);

        com.ll.demo.domain.group.group.entity.GroupMember gmA = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(a).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmB = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(b).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmC = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(c).build();

        when(groupRepository.findById(30L)).thenReturn(java.util.Optional.of(group));
        when(groupMemberRepository.findByGroup(group)).thenReturn(List.of(gmA, gmB, gmC));

        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of());

        QuoteListDto result = quoteService.getQuoteList(a, testDate, 30L);
        assertThat(result.unwrittenMembers()).hasSize(2);
        List<Long> ids = result.unwrittenMembers().stream().map(x -> x.memberId()).toList();
        assertThat(ids).containsExactlyInAnyOrder(2L, 3L);
    }

    @Test
    @DisplayName("unwrittenMembers: 한 멤버가 같은 날짜 여러 Quote를 가질 경우 작성자로 판단")
    void getQuoteList_MultipleQuotesPerAuthor() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        com.ll.demo.domain.group.group.entity.Group group = com.ll.demo.domain.group.group.entity.Group.builder().name("g").build();
        ReflectionTestUtils.setField(group, "id", 40L);

        Member a = Member.builder().nickname("A").build(); ReflectionTestUtils.setField(a, "id", 1L);
        Member b = Member.builder().nickname("B").build(); ReflectionTestUtils.setField(b, "id", 2L);

        com.ll.demo.domain.group.group.entity.GroupMember gmA = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(a).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmB = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(b).build();

        when(groupRepository.findById(40L)).thenReturn(java.util.Optional.of(group));
        when(groupMemberRepository.findByGroup(group)).thenReturn(List.of(gmA, gmB));

        Quote q1 = Quote.builder().author(b).content("b1").build(); ReflectionTestUtils.setField(q1, "id", 301L); ReflectionTestUtils.setField(q1, "createDate", LocalDateTime.now());
        Quote q2 = Quote.builder().author(b).content("b2").build(); ReflectionTestUtils.setField(q2, "id", 302L); ReflectionTestUtils.setField(q2, "createDate", LocalDateTime.now());
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(q1, q2));

        QuoteListDto result = quoteService.getQuoteList(a, testDate, 40L);
        // b wrote multiple quotes; since b is the only target member (a is current user and excluded), unwrittenMembers should be empty
        assertThat(result.unwrittenMembers()).isEmpty();
    }

    @Test
    @DisplayName("date range passed to repository matches requested date boundaries")
    void getQuoteList_DateRangeArguments() {
        LocalDate testDate = LocalDate.of(2026, 8, 29);

        // call
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of());

        quoteService.getQuoteList(sender, testDate, null);

        ArgumentCaptor<java.time.LocalDateTime> captor1 = ArgumentCaptor.forClass(java.time.LocalDateTime.class);
        ArgumentCaptor<java.time.LocalDateTime> captor2 = ArgumentCaptor.forClass(java.time.LocalDateTime.class);
        verify(quoteRepository, times(1)).findAllByAuthorsInAndDateRange(any(), captor1.capture(), captor2.capture());

        java.time.LocalDateTime start = captor1.getValue();
        java.time.LocalDateTime end = captor2.getValue();

        assertThat(start).isEqualTo(testDate.atStartOfDay());
        assertThat(end).isEqualTo(testDate.plusDays(1).atStartOfDay());
    }

    @Test
    @DisplayName("존재하지 않는 groupId는 404 오류를 던진다")
    void getQuoteList_NonexistentGroup_Throws404() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);
        when(groupRepository.findById(999999L)).thenReturn(Optional.empty());

        assertThrows(com.ll.demo.global.exceptions.GlobalException.class, () -> {
            quoteService.getQuoteList(sender, testDate, 999999L);
        });
    }

    @Test
    @DisplayName("실패: 그룹 멤버가 아니면 groupId 조회는 403이고 명언을 조회하지 않는다")
    void getQuoteList_NonMemberAccess_Forbidden() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        com.ll.demo.domain.group.group.entity.Group group = com.ll.demo.domain.group.group.entity.Group.builder().name("g").build();
        ReflectionTestUtils.setField(group, "id", 50L);

        Member b = Member.builder().nickname("B").build(); ReflectionTestUtils.setField(b, "id", 2L);
        Member c = Member.builder().nickname("C").build(); ReflectionTestUtils.setField(c, "id", 3L);

        com.ll.demo.domain.group.group.entity.GroupMember gmB = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(b).build();
        com.ll.demo.domain.group.group.entity.GroupMember gmC = com.ll.demo.domain.group.group.entity.GroupMember.builder().group(group).member(c).build();

        when(groupRepository.findById(50L)).thenReturn(Optional.of(group));
        when(groupMemberRepository.findByGroup(group)).thenReturn(List.of(gmB, gmC));

        GlobalException ex = assertThrows(GlobalException.class, () -> quoteService.getQuoteList(sender, testDate, 50L));

        assertThat(ex.getRsData().getStatusCode()).isEqualTo(403);
        verify(quoteRepository, never()).findAllByAuthorsInAndDateRange(any(), any(), any());
    }

    @Test
    @DisplayName("성공: 그룹 리더는 groupId로 그룹 멤버 명언을 조회할 수 있다")
    void getQuoteList_GroupLeader_Allowed() {
        LocalDate testDate = LocalDate.of(2024, 5, 20);

        Group group = Group.builder().name("g").leader(sender).build();
        ReflectionTestUtils.setField(group, "id", 60L);

        when(groupRepository.findById(60L)).thenReturn(Optional.of(group));
        when(groupMemberRepository.findByGroup(group))
                .thenReturn(List.of(new GroupMember(group, sender), new GroupMember(group, author)));
        when(quoteRepository.findAllByAuthorsInAndDateRange(any(), any(), any())).thenReturn(List.of(testQuote));

        QuoteListDto result = quoteService.getQuoteList(sender, testDate, 60L);

        assertThat(result.otherQuotes()).hasSize(1);
        assertThat(result.otherQuotes().get(0).id()).isEqualTo(100L);
        assertThat(result.unwrittenMembers()).isEmpty();
    }

    @Test
    @DisplayName("성공: groupId가 있으면 친구 여부와 무관하게 본인 제외 그룹원의 명언을 조회한다")
    void getFeed_withGroupId_usesGroupMembersExceptMe() {
        LocalDate date = LocalDate.now();
        Group group = Group.builder().name("햇살즈").leader(sender).build();
        ReflectionTestUtils.setField(group, "id", 10L);
        when(groupRepository.findById(10L)).thenReturn(Optional.of(group));
        when(groupMemberRepository.findByGroup(group))
                .thenReturn(List.of(new GroupMember(group, sender), new GroupMember(group, author)));
        when(quoteRepository.findFeedQuotes(List.of(2L), date.atStartOfDay(), date.plusDays(1).atStartOfDay()))
                .thenReturn(List.of(testQuote));
        when(memberRepository.findById(1L)).thenReturn(Optional.of(sender));

        PagedResponse<QuoteDetailResponse> result = quoteService.getFeed(1L, date, 10L);

        assertThat(result.getItems()).hasSize(1);
        verify(friendshipRepository, never()).findFriendIds(anyLong());
    }

    @Test
    @DisplayName("실패: 그룹 멤버가 아니면 403이고 조회하지 않는다")
    void getFeed_withGroupId_nonMember_forbidden() {
        LocalDate date = LocalDate.now();
        Group group = Group.builder().name("햇살즈").leader(author).build();
        when(groupRepository.findById(10L)).thenReturn(Optional.of(group));
        when(groupMemberRepository.findByGroup(group)).thenReturn(List.of(new GroupMember(group, author)));

        GlobalException ex = assertThrows(GlobalException.class, () -> quoteService.getFeed(1L, date, 10L));

        assertThat(ex.getMessage()).contains("403");
        verify(quoteRepository, never()).findFeedQuotes(any(), any(), any());
    }

    @Test
    @DisplayName("실패: 존재하지 않는 그룹이면 404")
    void getFeed_withGroupId_groupNotFound() {
        when(groupRepository.findById(10L)).thenReturn(Optional.empty());

        GlobalException ex = assertThrows(GlobalException.class, () -> quoteService.getFeed(1L, LocalDate.now(), 10L));

        assertThat(ex.getMessage()).contains("404");
    }

    @Test
    @DisplayName("회귀: groupId가 없고 친구가 없으면 안내 메시지를 반환한다")
    void getFeed_withoutGroupId_noFriends_returnsEmptyMessage() {
        when(friendshipRepository.findFriendIds(1L)).thenReturn(List.of());

        PagedResponse<QuoteDetailResponse> result = quoteService.getFeed(1L, LocalDate.now(), null);

        assertThat(result.getItems()).isEmpty();
        assertThat(result.getEmptyMessage()).contains("친구를 추가하면");
        verify(quoteRepository, never()).findFeedQuotes(any(), any(), any());
    }

    @Test
    @DisplayName("실패: 이미 태그된 명언에 태그 요청하면 400이고 요청이 저장되지 않는다")
    void requestTag_alreadyTagged_throws400() {
        when(quoteRepository.findById(100L)).thenReturn(Optional.of(testQuote));
        when(memberRepository.findById(3L)).thenReturn(Optional.of(requester));
        when(quoteTagRepository.existsByQuoteAndMember(testQuote, requester)).thenReturn(true);

        GlobalException ex = assertThrows(
                GlobalException.class,
                () -> quoteService.requestTag(3L, 100L)
        );

        assertThat(ex.getRsData().getStatusCode()).isEqualTo(400);
        assertThat(ex.getMessage()).contains("400-2");
        verify(quoteTagRequestRepository, never()).save(any());
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("성공: 태그되지 않았고 기존 요청이 없으면 PENDING 요청이 저장되고 알림이 생성된다")
    void requestTag_notTagged_savesPendingRequest() {
        when(quoteRepository.findById(100L)).thenReturn(Optional.of(testQuote));
        when(memberRepository.findById(3L)).thenReturn(Optional.of(requester));
        when(quoteTagRepository.existsByQuoteAndMember(testQuote, requester)).thenReturn(false);
        when(quoteTagRequestRepository.findByQuoteAndRequester(testQuote, requester)).thenReturn(Optional.empty());

        quoteService.requestTag(3L, 100L);

        ArgumentCaptor<QuoteTagRequest> captor =
                ArgumentCaptor.forClass(QuoteTagRequest.class);
        verify(quoteTagRequestRepository).save(captor.capture());

        assertThat(captor.getValue().getStatus()).isEqualTo(TagRequestStatus.PENDING);
        assertThat(captor.getValue().getRequester()).isEqualTo(requester);
        verify(notificationService).create(
                eq(author), eq(requester), eq("TAG_REQUEST"), anyString(), eq(100L)
        );
    }

    @Test
    @DisplayName("회귀: 이미 대기 중인 요청이 있으면 400이고 요청이 저장되지 않는다")
    void requestTag_alreadyRequested_throws400() {
        when(quoteRepository.findById(100L)).thenReturn(Optional.of(testQuote));
        when(memberRepository.findById(3L)).thenReturn(Optional.of(requester));
        when(quoteTagRepository.existsByQuoteAndMember(testQuote, requester)).thenReturn(false);
        when(quoteTagRequestRepository.findByQuoteAndRequester(testQuote, requester)).thenReturn(Optional.of(
                QuoteTagRequest.builder().quote(testQuote).requester(requester).status(TagRequestStatus.PENDING).build()));

        GlobalException ex = assertThrows(
                GlobalException.class,
                () -> quoteService.requestTag(3L, 100L)
        );

        assertThat(ex.getRsData().getStatusCode()).isEqualTo(400);
        assertThat(ex.getMessage()).contains("400-1");
        verify(quoteTagRequestRepository, never()).save(any());
    }

    private QuoteDetailResponse getSingleFeedItem() {
        LocalDate date = LocalDate.now();
        when(friendshipRepository.findFriendIds(1L)).thenReturn(List.of(2L));
        when(quoteRepository.findFeedQuotes(List.of(2L), date.atStartOfDay(), date.plusDays(1).atStartOfDay()))
                .thenReturn(List.of(testQuote));
        when(memberRepository.findById(1L)).thenReturn(Optional.of(sender));

        return quoteService.getFeed(1L, date, null).getItems().get(0);
    }

    @Test
    @DisplayName("성공: 피드의 myTagStatus는 태그되어 있으면 TAGGED다")
    void getFeed_myTagStatus_tagged() {
        when(quoteTagRepository.findAllWithMemberByQuoteIdIn(any())).thenReturn(List.of(new QuoteTag(testQuote, sender)));

        assertThat(getSingleFeedItem().myTagStatus()).isEqualTo("TAGGED");
    }

    @Test
    @DisplayName("성공: 피드의 myTagStatus는 태그되지 않고 요청 이력이 있으면 REQUESTED다")
    void getFeed_myTagStatus_requested() {
        when(quoteTagRequestRepository.findQuoteIdsByRequesterAndStatus(any(), any(), any())).thenReturn(java.util.Set.of(testQuote.getId()));

        assertThat(getSingleFeedItem().myTagStatus()).isEqualTo("REQUESTED");
    }

    @Test
    @DisplayName("성공: 피드의 myTagStatus는 태그도 요청도 없으면 NONE이다")
    void getFeed_myTagStatus_none() {
        assertThat(getSingleFeedItem().myTagStatus()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("내 명언 날짜 목록: 같은 날 여러 건은 하루로 합치고 최신 날짜 순으로 반환한다")
    void findMyQuoteDates_distinctDescending() {
        Quote q1 = Quote.builder().author(sender).content("a").build();
        ReflectionTestUtils.setField(q1, "createDate", LocalDateTime.of(2026, 9, 20, 18, 0));
        Quote q2 = Quote.builder().author(sender).content("b").build();
        ReflectionTestUtils.setField(q2, "createDate", LocalDateTime.of(2026, 9, 20, 9, 0));
        Quote q3 = Quote.builder().author(sender).content("c").build();
        ReflectionTestUtils.setField(q3, "createDate", LocalDateTime.of(2026, 9, 3, 12, 0));

        when(quoteRepository.findAllByAuthorIdAndCreateDateGreaterThanEqualAndCreateDateLessThanOrderByCreateDateDesc(
                eq(sender.getId()), any(), any())).thenReturn(List.of(q1, q2, q3));

        List<LocalDate> result = quoteService.findMyQuoteDates(sender.getId(), YearMonth.of(2026, 9));

        assertThat(result).containsExactly(LocalDate.of(2026, 9, 20), LocalDate.of(2026, 9, 3));
    }

    private final Member tagA = tagMember(11L, "A");
    private final Member tagB = tagMember(12L, "B");
    private final Member tagC = tagMember(13L, "C");

    private static Member tagMember(Long id, String nickname) {
        Member member = Member.builder().nickname(nickname).build();
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }

    private void givenExistingTags(Member... members) {
        org.mockito.Mockito.lenient().when(friendshipRepository.existsByMemberAndFriendAndStatus(any(), any(), any()))
                .thenReturn(true);
        when(quoteRepository.findById(100L)).thenReturn(Optional.of(testQuote));
        when(quoteTagRepository.findAllByQuote(testQuote)).thenReturn(
                java.util.Arrays.stream(members).map(m -> new QuoteTag(testQuote, m)).toList());
    }

    private void givenMembers(Member... members) {
        for (Member member : members) {
            when(memberRepository.findById(member.getId())).thenReturn(Optional.of(member));
        }
    }

    private List<Long> savedTagMemberIds(int expectedSaveCount) {
        ArgumentCaptor<QuoteTag> captor = ArgumentCaptor.forClass(QuoteTag.class);
        verify(quoteTagRepository, times(expectedSaveCount)).save(captor.capture());
        return captor.getAllValues().stream().map(qt -> qt.getMember().getId()).toList();
    }

    private void verifyTagNotifiedOnlyTo(Member receiver) {
        verify(notificationService, times(1)).create(any(), any(), any(), any(), any());
        verify(notificationService).create(eq(receiver), eq(author), eq("TAG"), anyString(), eq(100L));
    }

    @Test
    @DisplayName("태그 수정: 기존 태그를 그대로 재저장하면 알림을 보내지 않는다")
    void updateTags_sameTags_noNotification() {
        givenExistingTags(tagA, tagB);
        givenMembers(tagA, tagB);

        quoteService.updateTags(2L, 100L, List.of(11L, 12L));

        assertThat(savedTagMemberIds(2)).containsExactly(11L, 12L);
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("태그 수정: 새로 추가된 사용자에게만 알림을 보낸다")
    void updateTags_addedMember_notifiesOnlyAdded() {
        givenExistingTags(tagA, tagB);
        givenMembers(tagA, tagB, tagC);

        quoteService.updateTags(2L, 100L, List.of(11L, 12L, 13L));

        assertThat(savedTagMemberIds(3)).containsExactly(11L, 12L, 13L);
        verifyTagNotifiedOnlyTo(tagC);
    }

    @Test
    @DisplayName("태그 수정: 태그를 제거만 하면 알림을 보내지 않는다")
    void updateTags_removedMember_noNotification() {
        givenExistingTags(tagA, tagB);
        givenMembers(tagA);

        quoteService.updateTags(2L, 100L, List.of(11L));

        assertThat(savedTagMemberIds(1)).containsExactly(11L);
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("태그 수정: 일부 교체 시 새로 추가된 사용자에게만 알림을 보낸다")
    void updateTags_replacedMember_notifiesOnlyAdded() {
        givenExistingTags(tagA, tagB);
        givenMembers(tagB, tagC);

        quoteService.updateTags(2L, 100L, List.of(12L, 13L));

        assertThat(savedTagMemberIds(2)).containsExactly(12L, 13L);
        verify(quoteTagRepository).deleteAllByQuote(testQuote);
        verifyTagNotifiedOnlyTo(tagC);
    }

    @Test
    @DisplayName("태그 수정: 빈 목록이면 모든 태그를 제거하고 알림을 보내지 않는다")
    void updateTags_emptyList_removesAllWithoutNotification() {
        givenExistingTags(tagA, tagB);

        quoteService.updateTags(2L, 100L, List.of());

        verify(quoteTagRepository).deleteAllByQuote(testQuote);
        assertThat(savedTagMemberIds(0)).isEmpty();
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("태그 수정: null이면 모든 태그를 제거하고 알림을 보내지 않는다")
    void updateTags_null_removesAllWithoutNotification() {
        givenExistingTags(tagA, tagB);

        quoteService.updateTags(2L, 100L, null);

        verify(quoteTagRepository).deleteAllByQuote(testQuote);
        assertThat(savedTagMemberIds(0)).isEmpty();
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("태그 수정: 요청에 같은 ID가 중복되어도 태그와 알림은 한 번만 생성된다")
    void updateTags_duplicateIds_savesAndNotifiesOnce() {
        givenExistingTags();
        givenMembers(tagC);

        quoteService.updateTags(2L, 100L, List.of(13L, 13L));

        assertThat(savedTagMemberIds(1)).containsExactly(13L);
        verifyTagNotifiedOnlyTo(tagC);
    }

    @Test
    @DisplayName("태그 수정: 작성자가 아니면 403이고 태그와 알림을 변경하지 않는다")
    void updateTags_notAuthor_forbidden() {
        when(quoteRepository.findById(100L)).thenReturn(Optional.of(testQuote));

        GlobalException ex = assertThrows(GlobalException.class,
                () -> quoteService.updateTags(1L, 100L, List.of(11L)));

        assertThat(ex.getRsData().getStatusCode()).isEqualTo(403);
        verify(quoteTagRepository, never()).deleteAllByQuote(any());
        verify(quoteTagRepository, never()).save(any());
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("태그 수정: 명언이 없으면 404")
    void updateTags_quoteNotFound_throws404() {
        when(quoteRepository.findById(100L)).thenReturn(Optional.empty());

        GlobalException ex = assertThrows(GlobalException.class,
                () -> quoteService.updateTags(2L, 100L, List.of(11L)));

        assertThat(ex.getRsData().getStatusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("태그 수정: 존재하지 않는 회원 ID면 404")
    void updateTags_memberNotFound_throws404() {
        givenExistingTags();
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        GlobalException ex = assertThrows(GlobalException.class,
                () -> quoteService.updateTags(2L, 100L, List.of(99L)));

        assertThat(ex.getRsData().getStatusCode()).isEqualTo(404);
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }
}