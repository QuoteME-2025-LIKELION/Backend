package com.ll.demo.domain.group.group.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ll.demo.domain.block.entity.MemberBlock;
import com.ll.demo.domain.block.repository.MemberBlockRepository;
import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupJoinRequest;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.entity.InviteType;
import com.ll.demo.domain.group.group.entity.JoinStatus;
import com.ll.demo.domain.group.group.repository.GroupInviteLinkRepository;
import com.ll.demo.domain.group.group.repository.GroupJoinRequestRepository;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.notification.entity.Notification;
import com.ll.demo.domain.notification.repository.NotificationRepository;
import com.ll.demo.global.security.AuthTokenService;
import com.ll.demo.support.MutableClock;
import com.ll.demo.support.TestClockConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@Transactional
class GroupInviteLinkApiTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 22, 10, 0);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;
    @Autowired private EntityManager em;
    @Autowired private MemberRepository memberRepository;
    @Autowired private GroupRepository groupRepository;
    @Autowired private GroupMemberRepository groupMemberRepository;
    @Autowired private GroupJoinRequestRepository groupJoinRequestRepository;
    @Autowired private GroupInviteLinkRepository groupInviteLinkRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private MemberBlockRepository memberBlockRepository;
    @Autowired private AuthTokenService authTokenService;

    private Member leader;
    private Member member;
    private Member joiner;
    private Group group;

    @BeforeEach
    void setUp() {
        clock.setKst(NOW);
        leader = save("leader@test.com", "리더닉", true);
        member = save("member@test.com", "멤버닉", true);
        joiner = save("joiner@test.com", "참여자", true);
        group = groupRepository.save(Group.builder().name("무니니").motto("오늘도 한 줄씩").leader(leader).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(leader).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(member).build());
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private Member save(String email, String nickname, boolean completed) {
        return memberRepository.save(Member.builder().email(email).nickname(nickname)
                .password("password123").profileCompleted(completed).build());
    }

    private ResultActions perform(MockHttpServletRequestBuilder req, Member as) throws Exception {
        if (as != null) {
            req = req.header("Authorization", "Bearer " + authTokenService.genToken(as, 600));
        }
        return mvc.perform(req);
    }

    private void expectError(ResultActions actions, int status, String errorCode) throws Exception {
        actions.andExpect(status().is(status))
                .andExpect(jsonPath("$.resultCode").value(String.valueOf(status)))
                .andExpect(jsonPath("$.errorCode").value(errorCode));
    }

    private String createLink() throws Exception {
        String body = perform(post("/api/groups/" + group.getId() + "/invite-links"), leader)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private ResultActions join(String token, Member as) throws Exception {
        return perform(post("/api/groups/invite-links/" + token + "/join"), as);
    }

    @Test
    @DisplayName("링크 생성 201: 22자 이상 URL-safe 토큰, {frontUrl}/groups/invite/{token}, 7일 뒤 만료")
    void create_201() throws Exception {
        String body = perform(post("/api/groups/" + group.getId() + "/invite-links"), leader)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-29T10:00:00"))
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(body);
        String token = json.get("token").asText();

        assertThat(token).hasSizeGreaterThanOrEqualTo(22).matches("[A-Za-z0-9_-]+");
        assertThat(json.get("inviteUrl").asText()).isEqualTo("http://localhost:5173/groups/invite/" + token);
        assertThat(createLink()).isNotEqualTo(token);
    }

    @Test
    @DisplayName("새 링크를 만들면 기존 링크는 비활성화(410), DELETE로 현재 링크도 비활성화(410)")
    void recreate_and_revoke() throws Exception {
        String first = createLink();
        String second = createLink();

        expectError(perform(get("/api/groups/invite-links/" + first), null), 410, "INVITE_LINK_EXPIRED");
        perform(get("/api/groups/invite-links/" + second), null).andExpect(status().isOk());

        perform(delete("/api/groups/" + group.getId() + "/invite-links"), leader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultCode").value("200"));
        expectError(perform(get("/api/groups/invite-links/" + second), null), 410, "INVITE_LINK_EXPIRED");
        expectError(join(second, joiner), 410, "INVITE_LINK_EXPIRED");
    }

    @Test
    @DisplayName("생성·비활성화: 리더가 아니면 403, 없는 그룹 404")
    void create_revoke_errors() throws Exception {
        expectError(perform(post("/api/groups/" + group.getId() + "/invite-links"), member), 403, "NOT_GROUP_LEADER");
        expectError(perform(delete("/api/groups/" + group.getId() + "/invite-links"), member), 403, "NOT_GROUP_LEADER");
        expectError(perform(post("/api/groups/999999/invite-links"), leader), 404, "GROUP_NOT_FOUND");
        expectError(perform(delete("/api/groups/999999/invite-links"), leader), 404, "GROUP_NOT_FOUND");
    }

    @Test
    @DisplayName("미리보기: 비로그인 200·alreadyMember null, 로그인이면 true/false, 닉네임 등 개인정보 없음")
    void preview() throws Exception {
        String token = createLink();

        String body = perform(get("/api/groups/invite-links/" + token), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(group.getId()))
                .andExpect(jsonPath("$.name").value("무니니"))
                .andExpect(jsonPath("$.motto").value("오늘도 한 줄씩"))
                .andExpect(jsonPath("$.memberCount").value(2))
                .andExpect(jsonPath("$.maxMemberCount").value(5))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-29T10:00:00"))
                .andExpect(jsonPath("$.alreadyMember").isEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("\"alreadyMember\":null").doesNotContain("리더닉").doesNotContain("멤버닉");

        perform(get("/api/groups/invite-links/" + token), member).andExpect(jsonPath("$.alreadyMember").value(true));
        perform(get("/api/groups/invite-links/" + token), joiner).andExpect(jsonPath("$.alreadyMember").value(false));
    }

    @Test
    @DisplayName("미리보기·가입: 없는 토큰·삭제된 그룹 404, 만료 410")
    void notFound_and_expired() throws Exception {
        expectError(perform(get("/api/groups/invite-links/no-such-token"), null), 404, "INVITE_LINK_NOT_FOUND");
        expectError(join("no-such-token", joiner), 404, "INVITE_LINK_NOT_FOUND");

        String token = createLink();
        clock.setKst(NOW.plusDays(7));
        expectError(perform(get("/api/groups/invite-links/" + token), null), 410, "INVITE_LINK_EXPIRED");
        expectError(join(token, joiner), 410, "INVITE_LINK_EXPIRED");

        clock.setKst(NOW.plusDays(7).minusSeconds(1));
        perform(get("/api/groups/invite-links/" + token), null).andExpect(status().isOk());

        perform(delete("/api/groups/" + group.getId()), leader).andExpect(status().isOk());
        em.flush();
        expectError(perform(get("/api/groups/invite-links/" + token), null), 404, "INVITE_LINK_NOT_FOUND");
        assertThat(groupInviteLinkRepository.findByToken(token)).isEmpty();
    }

    @Test
    @DisplayName("가입 200: groupId 반환, 즉시 멤버, 대기 중 초대·가입 요청 삭제, 기존 그룹원에게 참여 알림 (차단 관계 제외)")
    void join_success() throws Exception {
        String token = createLink();
        GroupJoinRequest invite = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(group).inviter(leader).requester(joiner).status(JoinStatus.PENDING).type(InviteType.INVITE).build());
        GroupJoinRequest joinRequest = groupJoinRequestRepository.save(GroupJoinRequest.builder()
                .group(group).requester(joiner).status(JoinStatus.PENDING).type(InviteType.JOIN_REQUEST).build());
        notificationRepository.save(Notification.builder().receiver(joiner).sender(leader)
                .type("GROUP_INVITE").message("초대").targetId(group.getId()).build());
        memberBlockRepository.save(MemberBlock.builder().blocker(member).blocked(joiner).build());

        join(token, joiner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(group.getId()));

        assertThat(groupMemberRepository.existsByGroupAndMember(group, joiner)).isTrue();
        assertThat(groupJoinRequestRepository.findById(invite.getId())).isEmpty();
        assertThat(groupJoinRequestRepository.findById(joinRequest.getId())).isEmpty();
        assertThat(notificationRepository.findByReceiverIdAndTypeOrderByCreateDateDesc(joiner.getId(), "GROUP_INVITE")).isEmpty();
        assertThat(notificationRepository.findByReceiverIdAndTypeOrderByCreateDateDesc(leader.getId(), "GROUP_JOIN"))
                .extracting(Notification::getMessage)
                .containsExactly("참여자님이 그룹에 참여했습니다.");
        assertThat(notificationRepository.findByReceiverIdAndTypeOrderByCreateDateDesc(member.getId(), "GROUP_JOIN")).isEmpty();
    }

    @Test
    @DisplayName("가입 오류: 프로필 미완성 403, 이미 멤버 409, 정원 5명 409 GROUP_FULL, 비로그인 401")
    void join_errors() throws Exception {
        String token = createLink();
        Member incomplete = save("inc@test.com", "미완성", false);

        expectError(join(token, incomplete), 403, "PROFILE_NOT_COMPLETED");
        expectError(join(token, member), 409, "ALREADY_MEMBER");
        join(token, null).andExpect(status().isUnauthorized());

        for (int i = 0; i < 3; i++) {
            Member m = save("full" + i + "@test.com", "꽉" + i, true);
            groupMemberRepository.save(GroupMember.builder().group(group).member(m).build());
        }
        expectError(join(token, joiner), 409, "GROUP_FULL");
        assertThat(groupMemberRepository.countByGroup(group)).isEqualTo(5);
    }
}
