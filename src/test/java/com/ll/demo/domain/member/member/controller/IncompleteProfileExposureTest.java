package com.ll.demo.domain.member.member.controller;

import com.ll.demo.domain.friendship.friendship.entity.Friendship;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.repository.QuoteRepository;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IncompleteProfileExposureTest {

    @Autowired private MockMvc mvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FriendshipRepository friendshipRepository;
    @Autowired private GroupRepository groupRepository;
    @Autowired private GroupMemberRepository groupMemberRepository;
    @Autowired private QuoteRepository quoteRepository;
    @Autowired private AuthTokenService authTokenService;

    private Member me;
    private Member incomplete;
    private Member complete;

    @BeforeEach
    void setUp() {
        me = save("me@test.com", "나", true);
        incomplete = save("googlename@test.com", "구글이름", false);
        complete = save("complete@test.com", "구글완료", true);
    }

    private Member save(String email, String nickname, boolean completed) {
        return memberRepository.save(Member.builder().email(email).nickname(nickname)
                .password("password123").profileCompleted(completed).build());
    }

    private ResultActions perform(MockHttpServletRequestBuilder req, Member as) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + authTokenService.genToken(as, 600)));
    }

    private void friends(Member a, Member b) {
        friendshipRepository.save(Friendship.builder().member(a).friend(b).status(FriendshipStatus.ACCEPTED).build());
        friendshipRepository.save(Friendship.builder().member(b).friend(a).status(FriendshipStatus.ACCEPTED).build());
    }

    private void expectMemberNotFound(ResultActions actions) throws Exception {
        actions.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.resultCode").value("404"))
                .andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));
    }

    @Test
    @DisplayName("검색: 닉네임이 맞아도 프로필 미완성 회원은 members에서 빠지고 완성 회원만 남음")
    void search_excludesIncomplete() throws Exception {
        perform(get("/api/settings/search").param("keyword", "구글"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[*].id").value(hasItem(complete.getId().intValue())))
                .andExpect(jsonPath("$.members[*].id").value(not(hasItem(incomplete.getId().intValue()))));
    }

    @Test
    @DisplayName("검색: 그룹명으로 찾은 멤버에서도 프로필 미완성 회원 제외")
    void search_byGroupName_excludesIncomplete() throws Exception {
        Group group = groupRepository.save(Group.builder().name("햇살그룹").leader(complete).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(complete).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(incomplete).build());

        perform(get("/api/settings/search").param("keyword", "햇살"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[*].id").value(hasItem(complete.getId().intValue())))
                .andExpect(jsonPath("$.members[*].id").value(not(hasItem(incomplete.getId().intValue()))));
    }

    @Test
    @DisplayName("프로필 조회: 미완성 회원은 404 MEMBER_NOT_FOUND, 없는 회원도 같은 응답")
    void profile_incomplete_404() throws Exception {
        expectMemberNotFound(perform(get("/api/profile/" + incomplete.getId()), me));
        expectMemberNotFound(perform(get("/api/profile/999999"), me));
        perform(get("/api/profile/" + complete.getId()), me).andExpect(status().isOk());
    }

    @Test
    @DisplayName("본인 API: 미완성 회원도 내 프로필 조회는 그대로 200")
    void myProfile_stillWorks() throws Exception {
        perform(get("/api/profile"), incomplete)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("구글이름"))
                .andExpect(jsonPath("$.profileCompleted").value(false));
    }

    @Test
    @DisplayName("친구 요청: 미완성 회원 대상 404 MEMBER_NOT_FOUND")
    void friendRequest_incomplete_404() throws Exception {
        expectMemberNotFound(perform(post("/api/friends/request/" + incomplete.getId()), me));
    }

    @Test
    @DisplayName("그룹 초대: 미완성 회원 대상 404 MEMBER_NOT_FOUND")
    void groupInvite_incomplete_404() throws Exception {
        Group group = groupRepository.save(Group.builder().name("내그룹").leader(me).build());
        groupMemberRepository.save(GroupMember.builder().group(group).member(me).build());
        friends(me, incomplete);

        expectMemberNotFound(perform(post("/api/groups/" + group.getId() + "/invite/" + incomplete.getId()), me));
    }

    @Test
    @DisplayName("콕 찌르기: 미완성 회원 대상 404 MEMBER_NOT_FOUND")
    void poke_incomplete_404() throws Exception {
        friends(me, incomplete);
        expectMemberNotFound(perform(post("/api/pokes/" + incomplete.getId()), me));
    }

    @Test
    @DisplayName("태그 지정: 명언 작성·태그 수정 모두 미완성 회원 대상 404 MEMBER_NOT_FOUND")
    void tag_incomplete_404() throws Exception {
        friends(me, incomplete);
        String body = "{\"content\":\"오늘의 명언\",\"originalContent\":\"원문\",\"taggedMemberIds\":[" + incomplete.getId() + "]}";
        expectMemberNotFound(perform(post("/api/quotes").contentType(MediaType.APPLICATION_JSON).content(body), me));

        Quote quote = quoteRepository.save(Quote.builder().author(me).content("명언").originalContent("원문").build());
        expectMemberNotFound(perform(patch("/api/quotes/" + quote.getId() + "/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"taggedMemberIds\":[" + incomplete.getId() + "]}"), me));
    }

    @Test
    @DisplayName("친구 목록·친구 요청 목록에서도 미완성 회원 제외")
    void friendLists_excludeIncomplete() throws Exception {
        friends(me, incomplete);
        friends(me, complete);
        Member requester = save("req@test.com", "요청자", false);
        friendshipRepository.save(Friendship.builder().member(requester).friend(me).status(FriendshipStatus.REQUESTED).build());

        perform(get("/api/settings/friends-list"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem(complete.getId().intValue())))
                .andExpect(jsonPath("$[*].id").value(not(hasItem(incomplete.getId().intValue()))));

        perform(get("/api/friends/requests"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].senderId").value(not(hasItem(requester.getId().intValue()))));
    }
}
