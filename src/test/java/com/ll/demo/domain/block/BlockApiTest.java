package com.ll.demo.domain.block;

import com.ll.demo.domain.block.repository.MemberBlockRepository;
import com.ll.demo.domain.friendship.friendship.entity.Friendship;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupJoinRequest;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.entity.InviteType;
import com.ll.demo.domain.group.group.entity.JoinStatus;
import com.ll.demo.domain.group.group.repository.GroupJoinRequestRepository;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.notification.entity.Notification;
import com.ll.demo.domain.notification.repository.NotificationRepository;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.entity.QuoteTagRequest;
import com.ll.demo.domain.quote.entity.TagRequestStatus;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.domain.quote.repository.QuoteTagRequestRepository;
import com.ll.demo.global.security.AuthTokenService;
import com.ll.demo.global.time.KstTime;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BlockApiTest {

    @Autowired private MockMvc mvc;
    @Autowired private EntityManager em;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FriendshipRepository friendshipRepository;
    @Autowired private MemberBlockRepository memberBlockRepository;
    @Autowired private QuoteRepository quoteRepository;
    @Autowired private QuoteTagRequestRepository quoteTagRequestRepository;
    @Autowired private GroupRepository groupRepository;
    @Autowired private GroupMemberRepository groupMemberRepository;
    @Autowired private GroupJoinRequestRepository groupJoinRequestRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private AuthTokenService authTokenService;

    // a가 b를 차단하는 시나리오
    private Member a;
    private Member b;

    @BeforeEach
    void setUp() {
        a = save("blocker@test.com", "차단자", true);
        b = save("blocked@test.com", "라라진", true);
    }

    private Member save(String email, String nickname, boolean completed) {
        return memberRepository.save(Member.builder().email(email).nickname(nickname)
                .profileImage("https://img/" + nickname).password("password123").profileCompleted(completed).build());
    }

    private void friends(Member x, Member y) {
        friendshipRepository.save(Friendship.builder().member(x).friend(y).status(FriendshipStatus.ACCEPTED).build());
        friendshipRepository.save(Friendship.builder().member(y).friend(x).status(FriendshipStatus.ACCEPTED).build());
    }

    private ResultActions perform(MockHttpServletRequestBuilder req, Member as) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + authTokenService.genToken(as, 600)));
    }

    private void expectError(ResultActions actions, int status, String errorCode) throws Exception {
        actions.andExpect(status().is(status))
                .andExpect(jsonPath("$.resultCode").value(String.valueOf(status)))
                .andExpect(jsonPath("$.errorCode").value(errorCode));
    }

    private void block() throws Exception {
        perform(post("/api/blocks/" + b.getId()), a).andExpect(status().isCreated());
        em.flush();
        em.clear();
    }

    private Group groupWith(Member leader, Member... members) {
        Group group = groupRepository.save(Group.builder().name("그룹" + leader.getId()).leader(leader).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(leader).build());
        for (Member m : members) {
            groupMemberRepository.save(GroupMember.builder().group(group).member(m).build());
        }
        return group;
    }

    @Test
    @DisplayName("차단 201 / 해제 200 / 목록 GET: memberId·nickname·profileImageUrl·blockedAt")
    void block_unblock_list() throws Exception {
        block();

        perform(get("/api/blocks"), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].memberId").value(b.getId()))
                .andExpect(jsonPath("$[0].nickname").value("라라진"))
                .andExpect(jsonPath("$[0].profileImageUrl").value("https://img/라라진"))
                .andExpect(jsonPath("$[0].blockedAt").exists());
        perform(get("/api/blocks"), b).andExpect(jsonPath("$.length()").value(0));

        perform(delete("/api/blocks/" + b.getId()), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultCode").value("200"));
        assertThat(memberBlockRepository.count()).isZero();
    }

    @Test
    @DisplayName("오류: 자기 자신 400, 없는 회원·프로필 미완성 404, 이미 차단 409, 해제할 차단 없음 404")
    void block_errors() throws Exception {
        Member incomplete = save("inc@test.com", "미완성", false);

        expectError(perform(post("/api/blocks/" + a.getId()), a), 400, "SELF_BLOCK");
        expectError(perform(post("/api/blocks/999999"), a), 404, "MEMBER_NOT_FOUND");
        expectError(perform(post("/api/blocks/" + incomplete.getId()), a), 404, "MEMBER_NOT_FOUND");
        block();
        expectError(perform(post("/api/blocks/" + b.getId()), a), 409, "ALREADY_BLOCKED");
        expectError(perform(delete("/api/blocks/" + a.getId()), b), 404, "BLOCK_NOT_FOUND");
    }

    @Test
    @DisplayName("차단 즉시: 양방향 친구 관계, 대기 중 친구 요청·그룹 초대·태그 요청 삭제 (알림 없음)")
    void block_cleansRelations() throws Exception {
        friends(a, b);
        Member c = save("c@test.com", "씨", true);
        friendshipRepository.save(Friendship.builder().member(c).friend(a).status(FriendshipStatus.REQUESTED).build());

        Group aGroup = groupWith(a);
        Group bGroup = groupWith(b);
        GroupJoinRequest aInvitesB = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(aGroup).inviter(a).requester(b).status(JoinStatus.PENDING).type(InviteType.INVITE).build());
        GroupJoinRequest bInvitesA = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(bGroup).inviter(b).requester(a).status(JoinStatus.PENDING).type(InviteType.INVITE).build());
        GroupJoinRequest bJoinsA = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(aGroup).requester(b).status(JoinStatus.PENDING).type(InviteType.JOIN_REQUEST).build());
        GroupJoinRequest cJoinsA = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(aGroup).requester(c).status(JoinStatus.PENDING).type(InviteType.JOIN_REQUEST).build());

        Quote aQuote = quoteRepository.save(Quote.builder().author(a).content("에이 명언").originalContent("원문").build());
        Quote bQuote = quoteRepository.save(Quote.builder().author(b).content("비 명언").originalContent("원문").build());
        QuoteTagRequest bOnA = quoteTagRequestRepository.save(QuoteTagRequest.builder().quote(aQuote).requester(b).status(TagRequestStatus.PENDING).build());
        QuoteTagRequest aOnB = quoteTagRequestRepository.save(QuoteTagRequest.builder().quote(bQuote).requester(a).status(TagRequestStatus.PENDING).build());
        QuoteTagRequest cOnA = quoteTagRequestRepository.save(QuoteTagRequest.builder().quote(aQuote).requester(c).status(TagRequestStatus.PENDING).build());
        long notificationsBefore = notificationRepository.count();

        block();

        assertThat(friendshipRepository.findByMemberAndFriend(a, b)).isEmpty();
        assertThat(friendshipRepository.findByMemberAndFriend(b, a)).isEmpty();
        assertThat(friendshipRepository.existsByMemberAndFriendAndStatus(c, a, FriendshipStatus.REQUESTED)).isTrue();
        assertThat(groupJoinRequestRepository.findById(aInvitesB.getId())).isEmpty();
        assertThat(groupJoinRequestRepository.findById(bInvitesA.getId())).isEmpty();
        assertThat(groupJoinRequestRepository.findById(bJoinsA.getId())).isEmpty();
        assertThat(groupJoinRequestRepository.findById(cJoinsA.getId())).isPresent();
        assertThat(quoteTagRequestRepository.findById(bOnA.getId())).isEmpty();
        assertThat(quoteTagRequestRepository.findById(aOnB.getId())).isEmpty();
        assertThat(quoteTagRequestRepository.findById(cOnA.getId())).isPresent();
        assertThat(notificationRepository.count()).isEqualTo(notificationsBefore);
    }

    @Test
    @DisplayName("차단 후 양방향: 검색·프로필에서 사라지고, 해제 후 다시 보이지만 친구 관계는 복구되지 않음")
    void block_searchAndProfile_bothWays() throws Exception {
        friends(a, b);
        block();

        perform(get("/api/settings/search").param("keyword", "라라진"), a)
                .andExpect(jsonPath("$.members[*].id").value(not(hasItem(b.getId().intValue()))));
        perform(get("/api/settings/search").param("keyword", "차단자"), b)
                .andExpect(jsonPath("$.members[*].id").value(not(hasItem(a.getId().intValue()))));
        expectError(perform(get("/api/profile/" + b.getId()), a), 404, "MEMBER_NOT_FOUND");
        expectError(perform(get("/api/profile/" + a.getId()), b), 404, "MEMBER_NOT_FOUND");

        perform(delete("/api/blocks/" + b.getId()), a).andExpect(status().isOk());

        perform(get("/api/profile/" + b.getId()), a).andExpect(status().isOk());
        perform(get("/api/settings/search").param("keyword", "라라진"), a)
                .andExpect(jsonPath("$.members[*].id").value(hasItem(b.getId().intValue())));
        assertThat(friendshipRepository.findByMemberAndFriend(a, b)).isEmpty();
        assertThat(friendshipRepository.findByMemberAndFriend(b, a)).isEmpty();
        perform(get("/api/settings/friends-list"), a).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("같은 그룹이어도 그룹에서 내보내지 않고, 그룹 피드·unwrittenMembers에서만 서로 숨김")
    void block_groupFeed_bothWays() throws Exception {
        Member c = save("c@test.com", "씨", true);
        Group group = groupWith(a, b, c);
        quoteRepository.save(Quote.builder().author(a).content("에이 명언").originalContent("원문").build());
        quoteRepository.save(Quote.builder().author(b).content("비 명언").originalContent("원문").build());
        block();

        assertThat(groupMemberRepository.countByGroup(groupRepository.findById(group.getId()).orElseThrow())).isEqualTo(3);
        String today = LocalDate.now(KstTime.ZONE).toString();
        String gid = group.getId().toString();

        perform(get("/api/quotes").param("date", today).param("groupId", gid), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherQuotes.length()").value(0))
                .andExpect(jsonPath("$.unwrittenMembers[*].memberId").value(hasItem(c.getId().intValue())))
                .andExpect(jsonPath("$.unwrittenMembers[*].memberId").value(not(hasItem(b.getId().intValue()))));
        perform(get("/api/quotes").param("date", today).param("groupId", gid), b)
                .andExpect(jsonPath("$.otherQuotes.length()").value(0));
        perform(get("/api/quotes/feed").param("date", today).param("groupId", gid), b)
                .andExpect(jsonPath("$.data.items.length()").value(0));
        perform(get("/api/quotes/feed").param("date", today).param("groupId", gid), c)
                .andExpect(jsonPath("$.data.items.length()").value(2));
        perform(get("/api/quotes").param("date", today).param("groupId", gid), c)
                .andExpect(jsonPath("$.otherQuotes[*].authorNickname").value(hasItem("라라진")));
    }

    @Test
    @DisplayName("차단 후 친구 피드·unwrittenMembers에서 서로 제외 (차단 전 친구였던 경우 포함)")
    void block_friendFeed_bothWays() throws Exception {
        friends(a, b);
        quoteRepository.save(Quote.builder().author(b).content("비 명언").originalContent("원문").build());
        String today = LocalDate.now(KstTime.ZONE).toString();
        perform(get("/api/quotes/feed").param("date", today), a).andExpect(jsonPath("$.data.items.length()").value(1));

        block();

        perform(get("/api/quotes/feed").param("date", today), a).andExpect(jsonPath("$.data.items.length()").value(0));
        perform(get("/api/quotes").param("date", today), b)
                .andExpect(jsonPath("$.unwrittenMembers.length()").value(0));
    }

    @Test
    @DisplayName("기존 알림 중 상대가 보낸 것은 양방향 목록·미읽음 개수에서 제외, 새 알림·푸시는 생성하지 않음")
    void block_notifications_bothWays() throws Exception {
        notificationRepository.save(Notification.builder().receiver(a).sender(b).type("POKE").message("콕").targetId(b.getId()).build());
        notificationRepository.save(Notification.builder().receiver(b).sender(a).type("POKE").message("콕").targetId(a.getId()).build());
        notificationRepository.save(Notification.builder().receiver(a).type("GROUP_MOTTO").message("메시지 변경").targetId(1L).build());
        Group group = groupWith(a, b);
        block();

        perform(get("/api/notifications"), a).andExpect(jsonPath("$.length()").value(1));
        perform(get("/api/notifications/unread-count"), a).andExpect(jsonPath("$.count").value(1));
        perform(get("/api/notifications"), b).andExpect(jsonPath("$.length()").value(0));
        perform(get("/api/notifications/unread-count"), b).andExpect(jsonPath("$.count").value(0));

        // b가 그룹을 탈퇴해도 그룹장 a에게 탈퇴 알림이 만들어지지 않음
        perform(delete("/api/groups/" + group.getId() + "/members/" + b.getId()), b).andExpect(status().isOk());
        assertThat(notificationRepository.findByReceiverIdAndTypeOrderByCreateDateDesc(a.getId(), "GROUP_LEAVE")).isEmpty();
    }

    @Test
    @DisplayName("행동 제한: 차단한 쪽 403 BLOCKED_MEMBER, 차단당한 쪽 404 MEMBER_NOT_FOUND (친구 요청·콕·태그 요청·태그 지정·그룹 초대)")
    void block_interactions() throws Exception {
        friends(a, b);
        Quote aQuote = quoteRepository.save(Quote.builder().author(a).content("에이 명언").originalContent("원문").build());
        Quote bQuote = quoteRepository.save(Quote.builder().author(b).content("비 명언").originalContent("원문").build());
        Group aGroup = groupWith(a);
        Group bGroup = groupWith(b);
        block();

        expectError(perform(post("/api/friends/request/" + b.getId()), a), 403, "BLOCKED_MEMBER");
        expectError(perform(post("/api/friends/request/" + a.getId()), b), 404, "MEMBER_NOT_FOUND");

        expectError(perform(post("/api/pokes/" + b.getId()), a), 403, "BLOCKED_MEMBER");
        expectError(perform(post("/api/pokes/" + a.getId()), b), 404, "MEMBER_NOT_FOUND");

        expectError(perform(post("/api/quotes/" + bQuote.getId() + "/tag-request"), a), 403, "BLOCKED_MEMBER");
        expectError(perform(post("/api/quotes/" + aQuote.getId() + "/tag-request"), b), 404, "MEMBER_NOT_FOUND");

        expectError(perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .patch("/api/quotes/" + aQuote.getId() + "/tags")
                .contentType(MediaType.APPLICATION_JSON).content("{\"taggedMemberIds\":[" + b.getId() + "]}"), a),
                403, "BLOCKED_MEMBER");
        expectError(perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .patch("/api/quotes/" + bQuote.getId() + "/tags")
                .contentType(MediaType.APPLICATION_JSON).content("{\"taggedMemberIds\":[" + a.getId() + "]}"), b),
                404, "MEMBER_NOT_FOUND");

        expectError(perform(post("/api/groups/" + aGroup.getId() + "/invite/" + b.getId()), a), 403, "BLOCKED_MEMBER");
        expectError(perform(post("/api/groups/" + bGroup.getId() + "/invite/" + a.getId()), b), 404, "MEMBER_NOT_FOUND");
    }
}
