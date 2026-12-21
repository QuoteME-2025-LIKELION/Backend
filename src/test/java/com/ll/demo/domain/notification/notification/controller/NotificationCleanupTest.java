package com.ll.demo.domain.notification.notification.controller;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotificationCleanupTest {

    @Autowired private MockMvc mvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FriendshipRepository friendshipRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private QuoteRepository quoteRepository;
    @Autowired private QuoteTagRequestRepository quoteTagRequestRepository;
    @Autowired private GroupRepository groupRepository;
    @Autowired private GroupMemberRepository groupMemberRepository;
    @Autowired private GroupJoinRequestRepository groupJoinRequestRepository;
    @Autowired private AuthTokenService authTokenService;

    private Member a;
    private Member b;

    @BeforeEach
    void setUp() {
        a = save("a@test.com", "에이", true);
        b = save("b@test.com", "비", true);
    }

    private Member save(String email, String nickname, boolean completed) {
        return memberRepository.save(Member.builder().email(email).nickname(nickname)
                .password("password123").profileCompleted(completed).build());
    }

    private ResultActions perform(MockHttpServletRequestBuilder req, Member as) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + authTokenService.genToken(as, 600)));
    }

    private Notification notification(Member receiver, Member sender, String type, String message) {
        return notificationRepository.save(Notification.builder()
                .receiver(receiver).sender(sender).type(type).message(message).targetId(1L).build());
    }

    private Group groupLedBy(Member leader) {
        Group group = groupRepository.save(Group.builder().name("그룹" + leader.getId()).leader(leader).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(leader).build());
        return group;
    }

    @Test
    @DisplayName("좋아요: API는 그대로 동작하지만 LIKE 알림은 만들지 않음")
    void like_createsNoNotification() throws Exception {
        Quote quote = quoteRepository.save(Quote.builder().author(b).content("명언").originalContent("원문").build());

        perform(post("/api/quotes/" + quote.getId() + "/like"), a).andExpect(status().isOk());

        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(b.getId())).isEmpty();
        perform(get("/api/archives/likes"), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(quote.getId()));
    }

    @Test
    @DisplayName("기존 LIKE·거절 알림은 삭제하지 않고 목록·미읽음 개수에서만 제외, 초대 취소 알림은 유지")
    void existingHiddenNotifications_excluded() throws Exception {
        notification(a, b, "POKE", "비님이 콕 찔렀어요! 👋");
        notification(a, b, "LIKE", "비님이 당신의 명언을 좋아합니다.");
        notification(a, b, "FRIEND_REJECTED", "비님이 친구 요청을 거절했습니다.");
        notification(a, b, "GROUP_REJECT", "비님이 '그룹' 그룹 초대를 거절했습니다.");
        notification(a, b, "GROUP_REJECT", "'그룹' 그룹 가입 요청이 거절되었습니다.");
        notification(a, b, "GROUP_REJECT", "비님이 '그룹' 그룹 초대를 취소했습니다.");

        perform(get("/api/notifications"), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].type").value(containsInAnyOrder("POKE", "GROUP_REJECT")));
        perform(get("/api/notifications").param("category", "FRIEND"), a)
                .andExpect(jsonPath("$.length()").value(1));
        perform(get("/api/notifications/unread-count"), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(a.getId())).hasSize(6);
    }

    @Test
    @DisplayName("프로필 미완성 회원이 보낸 알림도 목록·미읽음 개수에서 제외")
    void incompleteSender_excluded() throws Exception {
        Member incomplete = save("inc@test.com", "구글이름", false);
        notification(a, incomplete, "FRIEND_REQUEST", "구글이름님이 친구 요청을 보냈습니다.");
        notification(a, null, "GROUP_MOTTO", "'그룹' 그룹 메시지가 변경되었어요");

        perform(get("/api/notifications"), a).andExpect(jsonPath("$.length()").value(1));
        perform(get("/api/notifications/unread-count"), a).andExpect(jsonPath("$.count").value(1));
    }

    @Test
    @DisplayName("친구 요청 거절: 상태는 REJECTED, 알림 없음")
    void friendReject_noNotification() throws Exception {
        Friendship req = friendshipRepository.save(Friendship.builder().member(a).friend(b).status(FriendshipStatus.REQUESTED).build());

        perform(post("/api/friends/requests/" + req.getId() + "/reject"), b).andExpect(status().isOk());

        assertThat(req.getStatus()).isEqualTo(FriendshipStatus.REJECTED);
        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(a.getId())).isEmpty();
    }

    @Test
    @DisplayName("그룹 초대 거절·가입 요청 거절: 상태는 REJECTED, 알림 없음")
    void groupRejects_noNotification() throws Exception {
        Group group = groupLedBy(a);
        GroupJoinRequest invite = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(group).inviter(a).requester(b).status(JoinStatus.PENDING).type(InviteType.INVITE).build());
        perform(post("/api/groups/invitations/" + invite.getId() + "/reject"), b).andExpect(status().isOk());

        Member c = save("c@test.com", "씨", true);
        GroupJoinRequest join = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(group).requester(c).status(JoinStatus.PENDING).type(InviteType.JOIN_REQUEST).build());
        perform(post("/api/groups/join-requests/" + join.getId() + "/reject"), a).andExpect(status().isOk());

        assertThat(invite.getStatus()).isEqualTo(JoinStatus.REJECTED);
        assertThat(join.getStatus()).isEqualTo(JoinStatus.REJECTED);
        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(a.getId())).isEmpty();
        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(c.getId())).isEmpty();
    }

    @Test
    @DisplayName("태그 요청 거절: 상태는 REJECTED, 알림 없음 / 수락 문구는 마침표")
    void tagRequest_rejectNoNotification_acceptMessage() throws Exception {
        Quote quote = quoteRepository.save(Quote.builder().author(a).content("명언").originalContent("원문").build());
        QuoteTagRequest rejected = quoteTagRequestRepository.save(QuoteTagRequest.builder()
                .quote(quote).requester(b).status(TagRequestStatus.PENDING).build());
        perform(post("/api/quotes/requests/" + rejected.getId() + "/reject"), a).andExpect(status().isOk());
        assertThat(rejected.getStatus()).isEqualTo(TagRequestStatus.REJECTED);
        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(b.getId())).isEmpty();

        rejected.reopen();
        perform(post("/api/quotes/requests/" + rejected.getId() + "/accept"), a).andExpect(status().isOk());
        assertThat(notificationRepository.findByReceiverIdOrderByCreateDateDesc(b.getId()))
                .extracting(Notification::getMessage)
                .containsExactly("에이님이 태그 요청을 수락했습니다.");
    }

    @Test
    @DisplayName("알림 설정: likeEnabled를 생략해도, false로 보내도 200이고 응답에는 likeEnabled가 없음")
    void settings_likeEnabledOptionalAndIgnored() throws Exception {
        String withoutLike = "{\"groupEnabled\":true,\"friendEnabled\":true,\"tagEnabled\":false,\"pokeEnabled\":true,"
                + "\"quoteReminderEnabled\":true,\"marketingEnabled\":false,\"quoteReminderTime\":\"21:30\"}";
        perform(put("/api/notifications/settings").contentType(MediaType.APPLICATION_JSON).content(withoutLike), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagEnabled").value(false))
                .andExpect(jsonPath("$.likeEnabled").doesNotExist());

        String withLikeFalse = "{\"groupEnabled\":true,\"friendEnabled\":true,\"tagEnabled\":true,\"pokeEnabled\":true,"
                + "\"likeEnabled\":false,\"quoteReminderEnabled\":true,\"marketingEnabled\":false}";
        perform(put("/api/notifications/settings").contentType(MediaType.APPLICATION_JSON).content(withLikeFalse), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.likeEnabled").doesNotExist());

        String withLikeNull = "{\"groupEnabled\":true,\"likeEnabled\":null}";
        perform(put("/api/notifications/settings").contentType(MediaType.APPLICATION_JSON).content(withLikeNull), a)
                .andExpect(status().isOk());

        perform(get("/api/notifications/settings"), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.likeEnabled").doesNotExist())
                .andExpect(jsonPath("$.groupEnabled").value(true));
        perform(get("/api/notifications/settings"), b)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.likeEnabled").doesNotExist());
    }
}
