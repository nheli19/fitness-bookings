package com.fitness.bookings.service;

import com.fitness.bookings.dto.MemberRequest;
import com.fitness.bookings.dto.MemberResponse;
import com.fitness.bookings.entity.Member;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.MemberMapper;
import com.fitness.bookings.repository.BookingRepository;
import com.fitness.bookings.repository.MemberRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final BookingRepository bookingRepository;
    private final MemberMapper memberMapper;

    public MemberService(MemberRepository memberRepository, BookingRepository bookingRepository,
                         MemberMapper memberMapper) {
        this.memberRepository = memberRepository;
        this.bookingRepository = bookingRepository;
        this.memberMapper = memberMapper;
    }

    public List<MemberResponse> getAll() {
        return memberRepository.findAll(Sort.by("id")).stream().map(memberMapper::toResponse).toList();
    }

    public MemberResponse getById(Long id) {
        Member member = memberRepository.findById(id).orElseThrow(() -> memberNotFound(id));
        return memberMapper.toResponse(member);
    }

    @Transactional
    public MemberResponse create(MemberRequest request) {
        return save(memberMapper.toEntity(request));
    }

    @Transactional
    public MemberResponse update(Long id, MemberRequest request) {
        Member member = lockMember(id);
        memberMapper.updateEntity(member, request);
        return save(member);
    }

    @Transactional
    public void delete(Long id) {
        Member member = lockMember(id);
        if (bookingRepository.existsByMemberId(id)) {
            throw new BusinessConflictException("Member with booking history cannot be deleted");
        }
        memberRepository.delete(member);
    }

    private MemberResponse save(Member member) {
        try {
            return memberMapper.toResponse(memberRepository.saveAndFlush(member));
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessConflictException("A member with this email already exists");
        }
    }

    private Member lockMember(Long id) {
        return memberRepository.findByIdForUpdate(id).orElseThrow(() -> memberNotFound(id));
    }

    private ResourceNotFoundException memberNotFound(Long id) {
        return new ResourceNotFoundException("Member not found with id: " + id);
    }
}
