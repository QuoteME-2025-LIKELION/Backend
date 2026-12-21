package com.ll.demo.domain.block.entity;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.global.jpa.entity.BaseTime;
import jakarta.persistence.*;
import lombok.*;

// blocker가 blocked를 차단. 차단 관계는 양방향으로 적용되지만 행은 차단한 쪽 기준 1건
@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Table(name = "member_blocks", uniqueConstraints = {
        @UniqueConstraint(name = "uk_member_block_blocker_blocked", columnNames = {"blocker_id", "blocked_id"})
})
public class MemberBlock extends BaseTime {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "blocker_id", nullable = false)
    private Member blocker;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "blocked_id", nullable = false)
    private Member blocked;
}
