package com.ll.demo.global.exceptions;

import com.ll.demo.global.rsData.RsData;
import com.ll.demo.standard.dto.Empty;
import lombok.Getter;

@Getter
public class GlobalException extends RuntimeException {
    private final RsData<Empty> rsData;
    private final ErrorCode errorCode;

    public GlobalException() {
        this("400-0", "에러");
    }

    public GlobalException(String msg) {
        this("400-0", msg);
    }

    public GlobalException(String resultCode, String msg) {
        super("resultCode=" + resultCode + ",msg=" + msg);
        this.rsData = RsData.of(resultCode + " - " + msg, new Empty());
        this.errorCode = null;
    }

    // 응답: resultCode=상태 코드, message="{상태}-{코드} - {문구}", errorCode=코드 이름
    public GlobalException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    public GlobalException(ErrorCode errorCode, String msg) {
        super("resultCode=" + errorCode.getStatus() + "-" + errorCode.name() + ",msg=" + msg);
        this.rsData = RsData.<Empty>of(errorCode.getStatus() + "-" + errorCode.name() + " - " + msg, new Empty())
                .withErrorCode(errorCode.name());
        this.errorCode = errorCode;
    }

    public static class E404 extends GlobalException {
        public E404() {
            super("404-0", "데이터를 찾을 수 없습니다.");
        }
    }
}
