package com.ll.demo.domain.poke.entity;

import static lombok.AccessLevel.PROTECTED;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.global.jpa.entity.BaseTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor(access = PROTECTED)
@Table(name = "poke", uniqueConstraints = {
        // 같은 사람에게 하루(KST) 1회. 동시 요청도 DB에서 막는다
        @UniqueConstraint(name = "uk_poke_sender_receiver_date", columnNames = {"sender_id", "receiver_id", "poke_date"})
})
public class Poke extends BaseTime {

    // 찌른 사람 (보낸 사람)
    @ManyToOne(fetch = FetchType.LAZY)
    private Member sender;

    // 찔린 사람 (받는 사람)
    @ManyToOne(fetch = FetchType.LAZY)
    private Member receiver;

    // 보낸 날짜 (KST). 기존 행 호환을 위해 DB 컬럼은 nullable, 신규 행은 항상 채운다
    @Column(name = "poke_date")
    private LocalDate pokeDate;
}
