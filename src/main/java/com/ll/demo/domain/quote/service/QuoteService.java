package com.ll.demo.domain.quote.service;

import com.ll.demo.domain.friendship.friendship.entity.Friendship;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.member.member.service.MemberAccessService;
import com.ll.demo.domain.member.member.service.MemberService;
import com.ll.demo.domain.notification.service.NotificationService;
import com.ll.demo.domain.quote.dto.*;
import com.ll.demo.domain.quote.entity.*;
import com.ll.demo.domain.quote.repository.*;
import com.ll.demo.global.dto.PagedResponse;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import com.ll.demo.global.time.KstTime;
import com.ll.demo.domain.poke.repository.PokeRepository;
import com.ll.demo.global.security.SecurityUser;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuoteService {

    private final QuoteRepository quoteRepository;
    private final QuoteLikeRepository quoteLikeRepository;
    private final MemberRepository memberRepository;
    private final MemberService memberService;
    private final QuoteTagRequestRepository quoteTagRequestRepository;
    private final QuoteTagRepository quoteTagRepository;
    private final NotificationService notificationService;
    private final FriendshipRepository friendshipRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupRepository groupRepository;
    private final BookmarkRepository bookmarkRepository;
    private final MemberAccessService memberAccessService;
    private final PokeRepository pokeRepository;
    private final KstTime kstTime;
    private final com.ll.demo.domain.report.repository.QuoteReportRepository quoteReportRepository;
    //  입력 검증

    /** 검증: 30자 초과 불가, 초성만 불가 (이모지·숫자·특수문자는 허용) */
    private void validateQuoteContent(String content) {
        if (content == null || content.isBlank()) {
            throw new GlobalException("400-1", "내용을 입력해주세요.");
        }
        if (content.codePointCount(0, content.length()) > 30) {
            throw new GlobalException("400-2", "30자를 초과한 글은 게시할 수 없습니다.");
        }
        if (isOnlyKoreanConsonants(content.replaceAll("\s", ""))) {
            throw new GlobalException("400-3", "초성으로만 이루어진 글은 게시할 수 없습니다.");
        }
    }

    /** 일반 문자 필수, 불량 텍스트 불가, 15자 이하 경고 (Gemini 호출·횟수 확인 전에 실행) */
    public void validateDiaryContent(String content) {
        if (content == null || content.isBlank()) {
            throw new GlobalException("400-1", "내용을 입력해주세요.");
        }
        if (!hasGeneralLetter(content)) {
            throw new GlobalException("400-7", "글자가 포함된 내용만 AI 추천을 받을 수 있어요.");
        }
        if (isLowQualityText(content)) {
            throw new GlobalException("400-3", "초성이나 특수문자로만 이루어진 글은 게시할 수 없습니다.");
        }
        if (content.trim().length() <= 15) {
            throw new GlobalException("400-4", "15자 이하의 글은 양질의 명언을 만들기 어려워요");
        }
    }

    /**
     * 저품질 텍스트 판별:
     *  - 한국어 자음(ㄱ~ㅎ)으로만 구성된 경우
     *  - 특수문자/공백으로만 구성된 경우
     */
    private boolean isLowQualityText(String text) {
        String noSpace = text.replaceAll("\\s", "");
        if (noSpace.isBlank()) return true;

        // 한국어 자음만
        if (isOnlyKoreanConsonants(noSpace)) return true;

        // 글자 또는 숫자가 하나도 없으면 특수문자만
        boolean onlySpecialChars = noSpace.chars().noneMatch(Character::isLetterOrDigit);
        return onlySpecialChars;
    }

    private boolean isOnlyKoreanConsonants(String noSpace) {
        return !noSpace.isEmpty() && noSpace.chars().allMatch(c -> c >= 0x3131 && c <= 0x314E);
    }

    /** 유니코드 문자(\p{L})가 하나라도 있으면 true. 한글 자음·모음(ㄱ-ㅎ, ㅏ-ㅣ)은 일반 문자로 보지 않는다 */
    private boolean hasGeneralLetter(String text) {
        return text.codePoints().anyMatch(cp -> Character.isLetter(cp) && !(cp >= 0x3131 && cp <= 0x3163));
    }

    //  명언 작성

    @Transactional
    public QuoteResponse createQuote(Long authorId, String content, String originalContent, String summary, List<Long> taggedMemberIds) {
        validateQuoteContent(content);
        validateOneQuotePerDay(authorId);

        Member author = memberRepository.findById(authorId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));

        Quote quote = Quote.builder()
                .author(author)
                .content(content)
                .originalContent(originalContent)
                .summary(summary)
                .build();

        quoteRepository.save(quote);

        if (taggedMemberIds != null && !taggedMemberIds.isEmpty()) {
            for (Long memberId : taggedMemberIds.stream().distinct().toList()) {
                if (author.getId().equals(memberId)) {
                    throw new GlobalException("400", "본인은 태그할 수 없습니다.");
                }
                // 없는 회원·프로필 미완성은 404 MEMBER_NOT_FOUND
                Member taggedMember = memberAccessService.getInteractableMember(author, memberId);
                validateTagTarget(author, taggedMember);
                quoteTagRepository.save(new QuoteTag(quote, taggedMember));

                notificationService.create(
                        taggedMember,
                        author,
                        "TAG",
                        author.getName() + "님이 글에 태그했습니다.",
                        quote.getId()
                );
            }
        }

        return new QuoteResponse(quote);
    }

    private void validateOneQuotePerDay(Long authorId) {
        // 하루 = 한국 시간 00:00 기준
        boolean hasQuoteToday = quoteRepository.existsByAuthorIdAndCreateDateBetween(
                authorId, kstTime.startOfToday(), kstTime.endOfToday());

        if (hasQuoteToday) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "오늘 이미 명언을 작성하셨습니다.");
        }
    }

    //  AI 사용량 정보

    public Map<String, Object> getAiUsageInfo(Long memberId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));

        LocalDate today = kstTime.today();
        int used = 0;
        if (today.equals(member.getAiUsageDate())) {
            used = member.getAiUsageCount();
        }
        int limit = memberService.getAiDailyLimit();
        int remaining = Math.max(0, limit - used);
        return Map.of("used", used, "remaining", remaining, "limit", limit);
    }

    //  좋아요

    @Transactional
    public void likeQuote(Member member, Long quoteId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        if (quoteLikeRepository.existsByQuoteAndMember(quote, member)) {
            return;
        }

        // 좋아요 알림·푸시는 보내지 않음 (좋아요 기록만 저장)
        quoteLikeRepository.save(new QuoteLike(quote, member));
    }

    @Transactional
    public void unlikeQuote(Member member, Long quoteId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        quoteLikeRepository.findByQuoteAndMember(quote, member)
                .ifPresent(quoteLikeRepository::delete);
    }

    public QuoteListDto getQuoteList(Member currentUser, LocalDate date, Long groupId) {
        // 차단 관계 회원·신고한 명언은 1회씩 조회해 메모리에서 제외
        Set<Long> hiddenMemberIds = memberAccessService.findHiddenMemberIds(currentUser.getId());
        Set<Long> reportedQuoteIds = quoteReportRepository.findReportedQuoteIds(currentUser.getId());

        // 다른 사람 명언 (그룹 필터 or 친구 필터)
        List<Member> targetMembers;
        if (groupId != null) {
            Group group = groupRepository.findById(groupId)
                    .orElseThrow(() -> new GlobalException("404", "그룹을 찾을 수 없습니다."));
            List<Member> groupMembers = groupMemberRepository.findByGroup(group).stream()
                    .map(GroupMember::getMember)
                    .toList();
            if (groupMembers.stream().noneMatch(m -> m.getId().equals(currentUser.getId()))) {
                throw new GlobalException("403", "그룹 멤버가 아닙니다.");
            }
            // 같은 그룹이어도 차단 관계면 피드에서만 숨김 (그룹에서 내보내지 않음)
            targetMembers = groupMembers.stream()
                    .filter(m -> !m.getId().equals(currentUser.getId()))
                    .filter(MemberAccessService::isExposable)
                    .filter(m -> !hiddenMemberIds.contains(m.getId()))
                    .toList();
        } else {
            targetMembers = friendshipRepository.findAllByMemberAndStatus(currentUser, FriendshipStatus.ACCEPTED).stream()
                    .map(Friendship::getFriend)
                    .filter(MemberAccessService::isExposable)
                    .filter(m -> !hiddenMemberIds.contains(m.getId()))
                    .toList();
        }

        LocalDateTime startDate = date.atStartOfDay();
        LocalDateTime endDate = date.plusDays(1).atStartOfDay();

        // 나와 대상 작성자의 명언만 DB에서 조회
        List<Member> authors = new ArrayList<>(targetMembers);
        authors.add(currentUser);
        List<Quote> quotes = quoteRepository.findAllByAuthorsInAndDateRange(authors, startDate, endDate);

        // 내 명언
        List<Quote> mine = quotes.stream()
                .filter(q -> q.getAuthor().getId().equals(currentUser.getId()))
                .toList();
        Set<Long> myBookmarkedIds = mine.isEmpty()
                ? Set.of()
                : bookmarkRepository.findBookmarkedQuoteIds(currentUser.getId(), mine.stream().map(Quote::getId).toList());
        List<MyQuoteResponse> myQuotes = mine.stream()
                .map(q -> MyQuoteResponse.from(q, getQuoteGroupName(q), myBookmarkedIds.contains(q.getId())))
                .toList();

        List<QuoteDetailResponse> otherQuotes = toDetailResponses(
                quotes.stream()
                        .filter(q -> !q.getAuthor().getId().equals(currentUser.getId()))
                        .filter(q -> targetMembers.contains(q.getAuthor()))
                        .filter(q -> !reportedQuoteIds.contains(q.getId()))
                        .toList(),
                currentUser.getId());

        // authors who have at least one quote in the date range
        Set<Long> authorsWithQuote = quotes.stream()
            .map(q -> q.getAuthor().getId())
            .collect(Collectors.toSet());

        // 오늘(KST) 내가 콕을 보낸 회원 ID를 한 번에 조회해 매핑 (N+1 방지)
        Set<Long> pokedTodayIds = pokeRepository.findReceiverIdsBySenderIdAndPokeDate(currentUser.getId(), kstTime.today());

        List<UnwrittenMemberResponse> unwrittenMembers = targetMembers.stream()
            .filter(m -> !authorsWithQuote.contains(m.getId()))
            .filter(m -> !m.getId().equals(currentUser.getId()))
            .map(m -> new UnwrittenMemberResponse(m.getId(), m.getNickname(), m.getProfileImage(), pokedTodayIds.contains(m.getId())))
            .toList();

        return new QuoteListDto(myQuotes, otherQuotes, unwrittenMembers);
    }

    private String getQuoteGroupName(Quote quote) {
        List<GroupMember> groupMembers = groupMemberRepository.findByMember(quote.getAuthor());
        if (!groupMembers.isEmpty()) {
            return groupMembers.get(0).getGroup().getName();
        }
        return "아직 그룹이 없습니다.";
    }

    private Long getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            return null;
        }
        if (authentication.getPrincipal() instanceof SecurityUser securityUser) {
            return securityUser.getMember().getId();
        }
        return null;
    }

    // 아카이브 조회
    public List<QuoteResponse> findMyQuotes(Long memberId, YearMonth month) {
        return toArchiveResponses(memberId, findMyQuoteEntities(memberId, month));
    }

    // 목록의 북마크 여부를 IN 쿼리 1회로 채움
    private List<QuoteResponse> toArchiveResponses(Long memberId, List<Quote> quotes) {
        if (quotes.isEmpty()) {
            return List.of();
        }

        List<Long> quoteIds = quotes.stream().map(Quote::getId).toList();
        Set<Long> bookmarkedIds = bookmarkRepository.findBookmarkedQuoteIds(memberId, quoteIds);

        return quotes.stream()
                .map(q -> new QuoteResponse(q, bookmarkedIds.contains(q.getId())))
                .collect(Collectors.toList());
    }

    public List<LocalDate> findMyQuoteDates(Long memberId, YearMonth month) {
        return findMyQuoteEntities(memberId, month).stream()
                .map(quote -> quote.getCreateDate().toLocalDate())
                .distinct()
                .toList();
    }

    private List<Quote> findMyQuoteEntities(Long memberId, YearMonth month) {
        if (month == null) {
            return quoteRepository.findAllByAuthorIdOrderByCreateDateDesc(memberId);
        }
        LocalDateTime monthStart = month.atDay(1).atStartOfDay();
        LocalDateTime nextMonthStart = month.plusMonths(1).atDay(1).atStartOfDay();
        return quoteRepository.findAllByAuthorIdAndCreateDateGreaterThanEqualAndCreateDateLessThanOrderByCreateDateDesc(
                memberId, monthStart, nextMonthStart);
    }

    public List<QuoteResponse> findLikedQuotes(Long memberId) {
        return toArchiveResponses(memberId, excludeReported(memberId, quoteRepository.findQuotesLikedByMember(memberId)));
    }

    // 내가 신고한 명언은 내 목록에서 숨김
    private List<Quote> excludeReported(Long memberId, List<Quote> quotes) {
        if (quotes.isEmpty()) {
            return quotes;
        }
        Set<Long> reportedQuoteIds = quoteReportRepository.findReportedQuoteIds(memberId);
        if (reportedQuoteIds.isEmpty()) {
            return quotes;
        }
        return quotes.stream().filter(q -> !reportedQuoteIds.contains(q.getId())).toList();
    }

    public List<QuoteResponse> findMyQuotesByDate(Long memberId, LocalDate date) {
        LocalDateTime startOfDay = date.atStartOfDay();
        LocalDateTime endOfDay = date.atTime(LocalTime.MAX);

        return toArchiveResponses(memberId,
                quoteRepository.findAllByAuthorIdAndCreateDateBetweenOrderByCreateDateDesc(memberId, startOfDay, endOfDay));
    }

    // 북마크

    @Transactional
    public void bookmarkQuote(Long memberId, Long quoteId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        if (bookmarkRepository.existsByMemberAndQuote(member, quote)) {
            throw new GlobalException("400-1", "이미 북마크한 명언입니다.");
        }

        bookmarkRepository.save(Bookmark.builder().member(member).quote(quote).build());
    }

    @Transactional
    public void unbookmarkQuote(Long memberId, Long quoteId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        bookmarkRepository.findByMemberAndQuote(member, quote)
                .ifPresentOrElse(bookmarkRepository::delete, () -> {
                    throw new GlobalException("404", "북마크 정보를 찾을 수 없습니다.");
                });
    }

    public List<QuoteResponse> findBookmarkedQuotes(Long memberId) {
        return toArchiveResponses(memberId, excludeReported(memberId, bookmarkRepository.findQuotesByMemberId(memberId)));
    }

    // 명언 작성일 기준 월별 북마크 조회, month가 없으면 전체
    public List<QuoteResponse> findBookmarkedQuotes(Long memberId, YearMonth month) {
        if (month == null) {
            return findBookmarkedQuotes(memberId);
        }
        return toArchiveResponses(memberId, excludeReported(memberId, bookmarkRepository.findQuotesByMemberIdAndQuoteCreateDate(
                memberId, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay())));
    }

    // 태그

    @Transactional
    public void updateTags(Long authorId, Long quoteId, List<Long> taggedMemberIds) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        if (!quote.getAuthor().getId().equals(authorId)) {
            throw new GlobalException("403", "수정 권한이 없습니다.");
        }

        Set<Long> previousTaggedMemberIds = quoteTagRepository.findAllByQuote(quote).stream()
                .map(qt -> qt.getMember().getId())
                .collect(Collectors.toSet());

        quoteTagRepository.deleteAllByQuote(quote);

        if (taggedMemberIds != null && !taggedMemberIds.isEmpty()) {
            for (Long memberId : taggedMemberIds.stream().distinct().toList()) {
                // 태그 요청 수락으로 이미 태그된 회원은 친구가 아니어도 유지
                Member taggedMember;
                if (previousTaggedMemberIds.contains(memberId)) {
                    taggedMember = memberRepository.findById(memberId)
                            .orElseThrow(() -> new GlobalException(ErrorCode.MEMBER_NOT_FOUND));
                } else {
                    if (quote.getAuthor().getId().equals(memberId)) {
                        throw new GlobalException("400", "본인은 태그할 수 없습니다.");
                    }
                    // 새로 지정하는 대상: 없는 회원·프로필 미완성은 404 MEMBER_NOT_FOUND
                    taggedMember = memberAccessService.getInteractableMember(quote.getAuthor(), memberId);
                    validateTagTarget(quote.getAuthor(), taggedMember);
                }
                quoteTagRepository.save(new QuoteTag(quote, taggedMember));

                if (!previousTaggedMemberIds.contains(memberId)) {
                    notificationService.create(
                            taggedMember,
                            quote.getAuthor(),
                            "TAG",
                            quote.getAuthor().getName() + "님이 글에 태그했습니다.",
                            quote.getId()
                    );
                }
            }
        }
    }

    // 작성자의 수락된 친구만 태그 가능 (본인 제외)
    private void validateTagTarget(Member author, Member target) {
        if (author.getId().equals(target.getId())) {
            throw new GlobalException("400", "본인은 태그할 수 없습니다.");
        }
        if (!friendshipRepository.existsByMemberAndFriendAndStatus(author, target, FriendshipStatus.ACCEPTED)) {
            throw new GlobalException("400", "친구만 태그할 수 있습니다.");
        }
    }

    @Transactional
    public void requestTag(Long requesterId, Long quoteId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        Member requester = memberRepository.findById(requesterId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));

        if (quoteTagRepository.existsByQuoteAndMember(quote, requester)) {
            throw new GlobalException("400-2", "이미 태그된 명언입니다.");
        }
        if (quote.getAuthor().getId().equals(requesterId)) {
            throw new GlobalException("400", "본인 글에는 태그 요청을 할 수 없습니다.");
        }
        memberAccessService.checkInteractable(requester, quote.getAuthor());

        QuoteTagRequest existing = quoteTagRequestRepository.findByQuoteAndRequester(quote, requester).orElse(null);
        if (existing != null && existing.getStatus() != TagRequestStatus.REJECTED) {
            throw new GlobalException("400-1", "이미 태그 요청을 보냈습니다.");
        }

        // 거절된 요청은 다시 대기 상태로 되돌림
        if (existing != null) {
            existing.reopen();
        } else {
            quoteTagRequestRepository.save(QuoteTagRequest.builder()
                    .quote(quote)
                    .requester(requester)
                    .status(TagRequestStatus.PENDING)
                    .build());
        }

        notificationService.create(
                quote.getAuthor(),
                requester,
                "TAG_REQUEST",
                requester.getName() + "님이 태그를 요청했습니다.",
                quote.getId()
        );
    }

    /** 내 태그 요청 상태 조회 (PENDING / ACCEPTED / REJECTED / NONE) */
    public String getMyTagRequestStatus(Long requesterId, Long quoteId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));
        Member requester = memberRepository.findById(requesterId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));

        return quoteTagRequestRepository.findByQuoteAndRequester(quote, requester)
                .map(req -> req.getStatus().name())
                .orElse("NONE");
    }

    @Transactional
    public void acceptTagRequest(Long authorId, Long requestId) {
        QuoteTagRequest request = quoteTagRequestRepository.findById(requestId)
                .orElseThrow(() -> new GlobalException("404", "존재하지 않는 요청입니다."));

        if (!request.getQuote().getAuthor().getId().equals(authorId)) {
            throw new GlobalException("403", "이 요청을 처리할 권한이 없습니다.");
        }

        if (request.getStatus() != TagRequestStatus.PENDING) {
            throw new GlobalException("400", "이미 처리된(수락/거절) 요청입니다.");
        }

        if (quoteTagRepository.existsByQuoteAndMember(request.getQuote(), request.getRequester())) {
            throw new GlobalException("400", "이미 태그된 사용자입니다.");
        }

        request.accept();

        quoteTagRepository.save(new QuoteTag(request.getQuote(), request.getRequester()));

        notificationService.create(
                request.getRequester(),
                request.getQuote().getAuthor(),
                "TAG_ACCEPTED",
                request.getQuote().getAuthor().getName() + "님이 태그 요청을 수락했습니다.",
                request.getQuote().getId()
        );
    }

    @Transactional
    public void rejectTagRequest(Long authorId, Long requestId) {
        QuoteTagRequest request = quoteTagRequestRepository.findById(requestId)
                .orElseThrow(() -> new GlobalException("404", "존재하지 않는 요청입니다."));

        if (!request.getQuote().getAuthor().getId().equals(authorId)) {
            throw new GlobalException("403", "이 요청을 처리할 권한이 없습니다.");
        }

        if (request.getStatus() != TagRequestStatus.PENDING) {
            throw new GlobalException("400", "이미 처리된 요청입니다.");
        }

        request.reject();
    }

    public List<QuoteTagRequestResponse> getPendingTagRequests(Long authorId, Long quoteId) {
        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException("404", "명언을 찾을 수 없습니다."));

        if (!quote.getAuthor().getId().equals(authorId)) {
            throw new GlobalException("403", "권한이 없습니다.");
        }

        return quoteTagRequestRepository.findAllByQuoteIdAndStatus(quoteId, TagRequestStatus.PENDING).stream()
                .map(QuoteTagRequestResponse::from)
                .collect(Collectors.toList());
    }

    public PagedResponse<QuoteDetailResponse> getFeed(Long memberId, LocalDate date, Long groupId) {
        List<Long> authorIds;
        if (groupId != null) {
            Group group = groupRepository.findById(groupId)
                    .orElseThrow(() -> new GlobalException("404", "그룹을 찾을 수 없습니다."));
            List<Long> groupMemberIds = groupMemberRepository.findByGroup(group).stream()
                    .map(groupMember -> groupMember.getMember().getId())
                    .toList();
            if (!groupMemberIds.contains(memberId)) {
                throw new GlobalException("403", "그룹 멤버가 아닙니다.");
            }
            authorIds = groupMemberIds.stream()
                    .filter(id -> !id.equals(memberId))
                    .toList();
            if (authorIds.isEmpty()) {
                return PagedResponse.empty("아직 아무도 명언을 작성하지 않았어요");
            }
        } else {
            authorIds = friendshipRepository.findFriendIds(memberId);
            if (authorIds.isEmpty()) {
                return PagedResponse.empty("친구를 추가하면 매일 피드에서 명언을 확인할 수 있어요");
            }
        }

        // 차단 관계 작성자와 내가 신고한 명언 제외 (각 1회 조회)
        Set<Long> hiddenMemberIds = memberAccessService.findHiddenMemberIds(memberId);
        authorIds = authorIds.stream().filter(id -> !hiddenMemberIds.contains(id)).toList();
        if (authorIds.isEmpty()) {
            return PagedResponse.empty("아직 아무도 명언을 작성하지 않았어요");
        }

        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();
        Set<Long> reportedQuoteIds = quoteReportRepository.findReportedQuoteIds(memberId);
        List<Quote> quotes = quoteRepository.findFeedQuotes(authorIds, start, end).stream()
                .filter(q -> !reportedQuoteIds.contains(q.getId()))
                .toList();

        if (quotes.isEmpty()) {
            return PagedResponse.empty("아직 아무도 명언을 작성하지 않았어요");
        }

        memberRepository.findById(memberId)
                .orElseThrow(() -> new GlobalException("404", "회원을 찾을 수 없습니다."));

        return PagedResponse.of(toDetailResponses(quotes, memberId));
    }

    // 좋아요·북마크·태그·태그 요청 여부를 목록 단위 IN 쿼리로 한 번에 조회
    private List<QuoteDetailResponse> toDetailResponses(List<Quote> quotes, Long viewerId) {
        if (quotes.isEmpty()) {
            return List.of();
        }

        List<Long> quoteIds = quotes.stream().map(Quote::getId).toList();
        Set<Long> likedIds = quoteLikeRepository.findLikedQuoteIds(viewerId, quoteIds);
        Set<Long> bookmarkedIds = bookmarkRepository.findBookmarkedQuoteIds(viewerId, quoteIds);
        Set<Long> requestedIds = quoteTagRequestRepository.findQuoteIdsByRequesterAndStatus(
                viewerId, quoteIds, TagRequestStatus.PENDING);
        Map<Long, List<QuoteTag>> tagsByQuoteId = quoteTagRepository.findAllWithMemberByQuoteIdIn(quoteIds).stream()
                .collect(Collectors.groupingBy(qt -> qt.getQuote().getId()));

        return quotes.stream()
                .map(q -> {
                    List<QuoteTag> quoteTags = tagsByQuoteId.getOrDefault(q.getId(), List.of());
                    List<String> taggedNicknames = quoteTags.stream()
                            .map(qt -> qt.getMember().getNickname())
                            .toList();
                    List<QuoteTagResponse> tags = quoteTags.stream()
                            .map(QuoteTagResponse::from)
                            .toList();
                    boolean isTagged = quoteTags.stream().anyMatch(qt -> qt.getMember().getId().equals(viewerId));
                    String myTagStatus = isTagged ? "TAGGED" : requestedIds.contains(q.getId()) ? "REQUESTED" : "NONE";
                    return QuoteDetailResponse.from(
                            q, taggedNicknames, likedIds.contains(q.getId()), bookmarkedIds.contains(q.getId()),
                            true, myTagStatus, tags
                    );
                })
                .toList();
    }
}
