package com.ll.demo.global.exceptions;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 프론트가 분기에 쓰는 오류 코드. 응답 본문의 errorCode 필드로 내려간다
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    // 회원
    MEMBER_NOT_FOUND(404, "회원을 찾을 수 없습니다."),
    BLOCKED_MEMBER(403, "차단한 회원입니다. 차단을 해제한 뒤 이용해 주세요."),
    PROFILE_NOT_COMPLETED(403, "프로필 설정을 먼저 완료해 주세요."),

    // 콕 찌르기
    SELF_POKE(400, "자기 자신은 찌를 수 없습니다."),
    NOT_FRIEND(403, "친구만 찌를 수 있습니다."),
    POKE_ALREADY_SENT_TODAY(409, "오늘은 이미 콕 찔렀어요."),
    RECEIVER_ALREADY_WROTE(409, "상대가 오늘 명언을 이미 작성했어요."),

    // 신고
    QUOTE_NOT_FOUND(404, "명언을 찾을 수 없습니다."),
    SELF_REPORT(400, "본인 명언은 신고할 수 없습니다."),
    REPORT_ALREADY_EXISTS(409, "이미 신고한 명언입니다."),
    INVALID_REPORT_REQUEST(400, "신고 사유를 확인해 주세요."),

    // 차단
    SELF_BLOCK(400, "자기 자신은 차단할 수 없습니다."),
    ALREADY_BLOCKED(409, "이미 차단한 회원입니다."),
    BLOCK_NOT_FOUND(404, "차단 내역을 찾을 수 없습니다."),

    // 그룹 초대 링크
    GROUP_NOT_FOUND(404, "그룹을 찾을 수 없습니다."),
    NOT_GROUP_LEADER(403, "그룹장만 할 수 있습니다."),
    INVITE_LINK_NOT_FOUND(404, "초대 링크를 찾을 수 없습니다."),
    INVITE_LINK_EXPIRED(410, "만료되었거나 비활성화된 초대 링크입니다."),
    ALREADY_MEMBER(409, "이미 이 그룹의 멤버입니다."),
    GROUP_FULL(409, "최대 인원 5명이 가득 차 들어갈 수 없어요");

    private final int status;
    private final String message;
}
