package com.ll.demo.domain.notification.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalTime;

// likeEnabled는 좋아요 알림 제거로 받지 않음. 기존 앱이 보내도 무시 (ignoreUnknown)
@JsonIgnoreProperties(ignoreUnknown = true)
public record NotificationSettingRequest(
        boolean groupEnabled,
        boolean friendEnabled,
        boolean tagEnabled,
        boolean pokeEnabled,
        boolean quoteReminderEnabled,
        boolean marketingEnabled,
        @JsonFormat(pattern = "HH:mm") LocalTime quoteReminderTime
) {}
