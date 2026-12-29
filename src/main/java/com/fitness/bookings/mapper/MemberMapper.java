package com.fitness.bookings.mapper;

import com.fitness.bookings.dto.MemberRequest;
import com.fitness.bookings.dto.MemberResponse;
import com.fitness.bookings.entity.Member;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class MemberMapper {

    public Member toEntity(MemberRequest request) {
        Member member = new Member();
        updateEntity(member, request);
        return member;
    }

    public void updateEntity(Member member, MemberRequest request) {
        member.update(
                request.firstName().strip(),
                request.lastName().strip(),
                request.email().strip().toLowerCase(Locale.ROOT),
                request.phone() == null ? null : request.phone().strip()
        );
    }

    public MemberResponse toResponse(Member member) {
        return new MemberResponse(member.getId(), member.getFirstName(), member.getLastName(),
                member.getEmail(), member.getPhone(), member.getTotalPenaltyFees());
    }
}
