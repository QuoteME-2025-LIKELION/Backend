package com.ll.demo.domain.group.group.entity;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.global.jpa.entity.BaseTime;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// 공유 링크로 그룹 초대. 그룹당 활성 링크는 1개 (새로 만들면 기존 링크 revoked)
@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Table(name = "group_invite_links")
public class GroupInviteLink extends BaseTime {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private Group group;

    // SecureRandom 32바이트 → URL-safe Base64(패딩 없음) 43자
    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", nullable = false)
    private Member createdBy;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    @Builder.Default
    private boolean revoked = false;

    public void revoke() {
        this.revoked = true;
    }

    public boolean isUsableAt(LocalDateTime now) {
        return !revoked && expiresAt.isAfter(now);
    }
}
