package com.ll.demo.domain.poke.repository;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.poke.entity.Poke;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Set;

public interface PokeRepository extends JpaRepository<Poke, Long> {

    // 그날(KST) 이미 찔렀는지
    boolean existsBySenderIdAndReceiverIdAndPokeDate(Long senderId, Long receiverId, LocalDate pokeDate);

    // 그날(KST) 내가 찌른 회원 ID 목록 (unwrittenMembers.pokedToday를 한 번에 채움)
    @Query("SELECT p.receiver.id FROM Poke p WHERE p.sender.id = :senderId AND p.pokeDate = :pokeDate")
    Set<Long> findReceiverIdsBySenderIdAndPokeDate(@Param("senderId") Long senderId, @Param("pokeDate") LocalDate pokeDate);

    // 내가 받은 콕 찌르기 개수
    long countByReceiverId(Long receiverId);

    @Modifying
    @Query("DELETE FROM Poke p WHERE p.sender = :member OR p.receiver = :member")
    void deleteAllByMember(@Param("member") Member member);
}
