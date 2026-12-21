package com.ll.demo.domain.report;

import com.ll.demo.domain.block.repository.MemberBlockRepository;
import com.ll.demo.domain.friendship.friendship.entity.Friendship;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.quote.entity.Bookmark;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.entity.QuoteLike;
import com.ll.demo.domain.quote.repository.BookmarkRepository;
import com.ll.demo.domain.quote.repository.QuoteLikeRepository;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.domain.report.entity.ReportStatus;
import com.ll.demo.domain.report.repository.QuoteReportRepository;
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

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class QuoteReportApiTest {

    @Autowired private MockMvc mvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FriendshipRepository friendshipRepository;
    @Autowired private QuoteRepository quoteRepository;
    @Autowired private BookmarkRepository bookmarkRepository;
    @Autowired private QuoteLikeRepository quoteLikeRepository;
    @Autowired private GroupRepository groupRepository;
    @Autowired private GroupMemberRepository groupMemberRepository;
    @Autowired private QuoteReportRepository quoteReportRepository;
    @Autowired private MemberBlockRepository memberBlockRepository;
    @Autowired private AuthTokenService authTokenService;

    private Member reporter;
    private Member author;
    private Member other;
    private Quote quote;
    private Group group;

    @BeforeEach
    void setUp() {
        reporter = save("reporter@test.com", "신고자");
        author = save("author@test.com", "작성자");
        other = save("other@test.com", "다른사람");
        friends(reporter, author);
        friends(other, author);
        group = groupRepository.save(Group.builder().name("신고그룹").leader(author).build());
        for (Member m : new Member[]{author, reporter, other}) {
            groupMemberRepository.save(GroupMember.builder().group(group).member(m).build());
        }
        quote = quoteRepository.save(Quote.builder().author(author).content("신고될 명언").originalContent("원문").build());
        bookmarkRepository.save(Bookmark.builder().member(reporter).quote(quote).build());
        bookmarkRepository.save(Bookmark.builder().member(other).quote(quote).build());
        quoteLikeRepository.save(new QuoteLike(quote, reporter));
    }

    private Member save(String email, String nickname) {
        return memberRepository.save(Member.builder().email(email).nickname(nickname).password("password123").build());
    }

    private void friends(Member a, Member b) {
        friendshipRepository.save(Friendship.builder().member(a).friend(b).status(FriendshipStatus.ACCEPTED).build());
        friendshipRepository.save(Friendship.builder().member(b).friend(a).status(FriendshipStatus.ACCEPTED).build());
    }

    private ResultActions perform(MockHttpServletRequestBuilder req, Member as) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + authTokenService.genToken(as, 600)));
    }

    private ResultActions report(Member as, Long quoteId, String body) throws Exception {
        MockHttpServletRequestBuilder req = post("/api/quotes/" + quoteId + "/reports");
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return perform(req, as);
    }

    private void expectError(ResultActions actions, int status, String errorCode) throws Exception {
        actions.andExpect(status().is(status)).andExpect(jsonPath("$.errorCode").value(errorCode));
    }

    private void expectQuoteVisible(Member viewer, boolean visible) throws Exception {
        String today = LocalDate.now(com.ll.demo.global.time.KstTime.ZONE).toString();
        int id = quote.getId().intValue();
        var matcher = visible ? hasItem(id) : not(hasItem(id));
        perform(get("/api/quotes").param("date", today), viewer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherQuotes[*].id").value(matcher));
        perform(get("/api/quotes").param("date", today).param("groupId", group.getId().toString()), viewer)
                .andExpect(jsonPath("$.otherQuotes[*].id").value(matcher));
        perform(get("/api/quotes/feed").param("date", today), viewer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].id").value(matcher));
        perform(get("/api/quotes/feed").param("date", today).param("groupId", group.getId().toString()), viewer)
                .andExpect(jsonPath("$.data.items[*].id").value(matcher));
        perform(get("/api/archives/bookmarks"), viewer)
                .andExpect(jsonPath("$[*].id").value(matcher));
    }

    @Test
    @DisplayName("신고 성공 201: 신고자에게만 전체·그룹 피드, 북마크, 좋아요 목록에서 숨김, 다른 사용자는 그대로 보임")
    void report_hidesOnlyForReporter() throws Exception {
        expectQuoteVisible(reporter, true);

        report(reporter, quote.getId(), "{\"reason\":\"SPAM\",\"blockAuthor\":false}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resultCode").value("201-1"));

        assertThat(quoteReportRepository.findAll()).singleElement()
                .satisfies(r -> assertThat(r.getStatus()).isEqualTo(ReportStatus.PENDING));
        expectQuoteVisible(reporter, false);
        perform(get("/api/archives/likes"), reporter).andExpect(jsonPath("$.length()").value(0));
        expectQuoteVisible(other, true);
        assertThat(memberBlockRepository.count()).isZero();
    }

    @Test
    @DisplayName("blockAuthor=true: 같은 트랜잭션에서 작성자 차단, 친구 관계 삭제")
    void report_withBlockAuthor() throws Exception {
        report(reporter, quote.getId(), "{\"reason\":\"ABUSE\",\"detail\":\"욕설\",\"blockAuthor\":true}")
                .andExpect(status().isCreated());

        assertThat(memberBlockRepository.existsByBlockerIdAndBlockedId(reporter.getId(), author.getId())).isTrue();
        assertThat(friendshipRepository.existsByMemberAndFriend(reporter, author)).isFalse();
        assertThat(friendshipRepository.existsByMemberAndFriend(author, reporter)).isFalse();
    }

    @Test
    @DisplayName("오류: 없는 명언 404, 본인 명언 400, 중복 신고 409")
    void report_errors() throws Exception {
        expectError(report(reporter, 999_999L, "{\"reason\":\"SPAM\"}"), 404, "QUOTE_NOT_FOUND");
        expectError(report(author, quote.getId(), "{\"reason\":\"SPAM\"}"), 400, "SELF_REPORT");

        report(reporter, quote.getId(), "{\"reason\":\"SEXUAL\"}").andExpect(status().isCreated());
        expectError(report(reporter, quote.getId(), "{\"reason\":\"PERSONAL_INFO\"}"), 409, "REPORT_ALREADY_EXISTS");
    }

    @Test
    @DisplayName("오류 400 INVALID_REPORT_REQUEST: reason 누락·잘못된 값·본문 없음, OTHER인데 detail 없음, 300자 초과")
    void report_invalidRequests() throws Exception {
        expectError(report(reporter, quote.getId(), "{\"detail\":\"내용\"}"), 400, "INVALID_REPORT_REQUEST");
        expectError(report(reporter, quote.getId(), "{\"reason\":\"NOPE\"}"), 400, "INVALID_REPORT_REQUEST");
        expectError(report(reporter, quote.getId(), null), 400, "INVALID_REPORT_REQUEST");
        expectError(report(reporter, quote.getId(), "{\"reason\":\"OTHER\"}"), 400, "INVALID_REPORT_REQUEST");
        expectError(report(reporter, quote.getId(), "{\"reason\":\"OTHER\",\"detail\":\"   \"}"), 400, "INVALID_REPORT_REQUEST");
        String tooLong = "가".repeat(301);
        expectError(report(reporter, quote.getId(), "{\"reason\":\"SPAM\",\"detail\":\"" + tooLong + "\"}"), 400, "INVALID_REPORT_REQUEST");

        String max = "가".repeat(300);
        report(reporter, quote.getId(), "{\"reason\":\"OTHER\",\"detail\":\"" + max + "\"}").andExpect(status().isCreated());
    }
}
