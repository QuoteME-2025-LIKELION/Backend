package com.ll.demo.global.push;

import java.util.Map;

public record PushMessage(String title, String body, Map<String, String> data) {
    // 모든 푸시 알림의 제목 (이 상수 한 곳에서만 관리)
    public static final String APP_TITLE = "Quote Me";
}
