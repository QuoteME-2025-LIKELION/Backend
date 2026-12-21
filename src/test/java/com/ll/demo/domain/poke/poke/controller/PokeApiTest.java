package com.ll.demo.domain.poke.poke.controller;

import com.ll.demo.domain.friendship.friendship.entity.Friendship;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.poke.repository.PokeRepository;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.global.security.AuthTokenService;
import com.ll.demo.support.MutableClock;
import com.ll.demo.support.TestClockConfig;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@Transactional
class PokeApiTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);

    @Autowired private MockMvc mvc;
    @Autowired private MutableClock clock;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FriendshipRepository friendshipRepository;
    @Autowired private QuoteRepository quoteRepository;
    @Autowired private PokeRepository pokeRepository;
    @Autowired private AuthTokenService authTokenService;

    private Member me;
    private Member friend;
    private Member stranger;

    @BeforeEach
    void setUp() {
        clock.setKst(DAY.atTime(12, 0));
        me = save("me@test.com", "나");
        friend = save("friend@test.com", "친구");
        stranger = save("stranger@test.com", "남");
        friendshipRepository.save(Friendship.builder().member(me).friend(friend).status(FriendshipStatus.ACCEPTED).build());
        friendshipRepository.save(Friendship.builder().member(friend).friend(me).status(FriendshipStatus.ACCEPTED).build());
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private Member save(String email, String nickname) {
        return memberRepository.save(Member.builder().email(email).nickname(nickname).password("password123").build());
    }

    private ResultActions poke(Member from, Long toId) throws Exception {
        return mvc.perform(post("/api/pokes/" + toId)
                .header("Authorization", "Bearer " + authTokenService.genToken(from, 600)));
    }

    private void expectError(ResultActions actions, int status, String errorCode) throws Exception {
        actions.andExpect(status().is(status))
                .andExpect(jsonPath("$.resultCode").value(String.valueOf(status)))
                .andExpect(jsonPath("$.errorCode").value(errorCode));
    }

    @Test
    @DisplayName("성공: 201, poke_date는 오늘(KST)")
    void poke_201() throws Exception {
        poke(me, friend.getId()).andExpect(status().isCreated());

        assertThat(pokeRepository.existsBySenderIdAndReceiverIdAndPokeDate(me.getId(), friend.getId(), DAY)).isTrue();
    }

    @Test
    @DisplayName("오류: 자기 자신 400 SELF_POKE, 친구 아님 403 NOT_FRIEND, 없는 회원 404 MEMBER_NOT_FOUND")
    void poke_errors() throws Exception {
        expectError(poke(me, me.getId()), 400, "SELF_POKE");
        expectError(poke(me, stranger.getId()), 403, "NOT_FRIEND");
        expectError(poke(me, 999_999L), 404, "MEMBER_NOT_FOUND");
    }

    @Test
    @DisplayName("오늘 이미 보냄 → 409 POKE_ALREADY_SENT_TODAY")
    void poke_twiceSameDay_409() throws Exception {
        poke(me, friend.getId()).andExpect(status().isCreated());
        expectError(poke(me, friend.getId()), 409, "POKE_ALREADY_SENT_TODAY");
    }

    @Test
    @DisplayName("상대가 오늘 명언 작성 완료 → 409 RECEIVER_ALREADY_WROTE")
    void poke_receiverWrote_409() throws Exception {
        quoteRepository.save(Quote.builder().author(friend).content("오늘 명언").originalContent("원문").build());

        expectError(poke(me, friend.getId()), 409, "RECEIVER_ALREADY_WROTE");
    }

    @Test
    @DisplayName("KST 경계: 23:59에 보낸 뒤 같은 날은 409, 00:00이 되면 다른 날이라 201")
    void poke_kstMidnightBoundary() throws Exception {
        clock.setKst(DAY.atTime(23, 59, 59));
        poke(me, friend.getId()).andExpect(status().isCreated());
        expectError(poke(me, friend.getId()), 409, "POKE_ALREADY_SENT_TODAY");

        clock.setKst(DAY.plusDays(1).atStartOfDay());
        poke(me, friend.getId()).andExpect(status().isCreated());

        assertThat(pokeRepository.existsBySenderIdAndReceiverIdAndPokeDate(me.getId(), friend.getId(), DAY)).isTrue();
        assertThat(pokeRepository.existsBySenderIdAndReceiverIdAndPokeDate(me.getId(), friend.getId(), DAY.plusDays(1))).isTrue();
    }

    @Test
    @DisplayName("KST 경계: 전날 23:59에 쓴 명언은 00:00 이후 콕을 막지 않음")
    void poke_quoteYesterday_doesNotBlock() throws Exception {
        clock.setKst(DAY.atTime(23, 59));
        quoteRepository.saveAndFlush(Quote.builder().author(friend).content("어제 명언").originalContent("원문").build());
        expectError(poke(me, friend.getId()), 409, "RECEIVER_ALREADY_WROTE");

        clock.setKst(DAY.plusDays(1).atTime(0, 0));
        poke(me, friend.getId()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("GET /api/quotes: 오늘 콕 보낸 미작성 친구는 pokedToday=true, 다음 날엔 false")
    void unwrittenMembers_pokedToday() throws Exception {
        Member other = save("other@test.com", "다른친구");
        friendshipRepository.save(Friendship.builder().member(me).friend(other).status(FriendshipStatus.ACCEPTED).build());
        poke(me, friend.getId()).andExpect(status().isCreated());

        String token = "Bearer " + authTokenService.genToken(me, 600);
        mvc.perform(get("/api/quotes").param("date", DAY.toString()).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unwrittenMembers[?(@.memberId == " + friend.getId() + ")].pokedToday").value(true))
                .andExpect(jsonPath("$.unwrittenMembers[?(@.memberId == " + other.getId() + ")].pokedToday").value(false));

        clock.setKst(DAY.plusDays(1).atTime(9, 0));
        mvc.perform(get("/api/quotes").param("date", DAY.plusDays(1).toString()).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unwrittenMembers[?(@.memberId == " + friend.getId() + ")].pokedToday").value(false));
    }

    @Test
    @DisplayName("AI 하루 한도도 KST 기준: 23:59 사용분은 00:00 이후 초기화")
    void aiUsage_resetsAtKstMidnight() throws Exception {
        me.setAiUsageDate(DAY);
        me.setAiUsageCount(1);
        memberRepository.saveAndFlush(me);
        String token = "Bearer " + authTokenService.genToken(me, 600);

        clock.setKst(DAY.atTime(23, 59));
        mvc.perform(get("/api/quotes/ai-usage").header("Authorization", token))
                .andExpect(jsonPath("$.used").value(1));

        clock.setKst(LocalDateTime.of(DAY.plusDays(1), java.time.LocalTime.MIDNIGHT));
        mvc.perform(get("/api/quotes/ai-usage").header("Authorization", token))
                .andExpect(jsonPath("$.used").value(0));
    }
}
