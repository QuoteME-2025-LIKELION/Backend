package com.ll.demo.global.rsData;

import com.fasterxml.jackson.annotation.JsonInclude;

// 응답 데이터
public class RsData<T> {

    private final String resultCode;
    private final String message;
    private final T data;
    // ErrorCode로 던진 오류에만 채움 (null이면 응답에서 생략되어 기존 응답 형식 유지)
    private final String errorCode;

    private RsData(String resultCode, String message, T data) {
        this(resultCode, message, data, null);
    }

    private RsData(String resultCode, String message, T data, String errorCode) {
        this.resultCode = resultCode;
        this.message = message;
        this.data = data;
        this.errorCode = errorCode;
    }

    public RsData<T> withErrorCode(String errorCode) {
        return new RsData<>(resultCode, message, data, errorCode);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String getErrorCode() {
        return errorCode;
    }

    // 기존 방식 지원
    public static <T> RsData<T> of(String message, T data) {
        String resultCode = "200";

        if (message != null && message.length() >= 3) {
            resultCode = message.substring(0, 3);
        }

        return new RsData<>(resultCode, message, data);
    }

    // 새 방식 추가
    public static <T> RsData<T> of(String resultCode, String message, T data) {
        return new RsData<>(resultCode, message, data);
    }

    public String getResultCode() {
        return resultCode;
    }

    public String getMessage() {
        return message;
    }

    public T getData() {
        return data;
    }

    public <U> RsData<U> newDataOf(U data) {
        return new RsData<>(resultCode, message, data, errorCode);
    }

    public int getStatusCode() {
        if (resultCode == null || resultCode.isEmpty()) {
            return 200;
        }

        try {
            return Integer.parseInt(resultCode.substring(0, 3));
        } catch (Exception e) {
            return 200;
        }
    }
}